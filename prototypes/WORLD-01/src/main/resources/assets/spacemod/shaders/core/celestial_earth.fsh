#version 150

uniform sampler2D Background;
uniform sampler2D SurfaceMap;
uniform sampler2D WaterMap;
uniform sampler2D CloudMap;
uniform sampler2D SolarColumns;
uniform vec3 CentreDir;
uniform float RadiusRatio;
uniform float GroundRadius;
uniform mat3 Orient;
uniform vec3 SunDir;

in vec3 viewRay;
out vec4 fragColor;

const float PI = 3.14159265;
const float AIR_HEIGHT = 100000.0;
const float CLOUD_HEIGHT = 8000.0;
// WORLD-01: how far above or below the clouds a viewer is, m, when they are seen in full.
const float CLOUD_FADE = 8000.0;
const vec3 RAYLEIGH = vec3(5.8, 13.5, 33.1) * 1e-6;
const float MIE_SCATTER = 4.0e-6;
const float MIE_EXTINCTION = 4.4e-6;

vec3 solarLight(vec3 point) {
    float r = length(point);
    float mu = dot(point, SunDir) / r;
    float horizon = -sqrt(max(0.0, 1.0 - 1.0 / (r * r)));
    if (mu < horizon) {
        return vec3(0.0); // the solid Earth blocks the ray to the Sun
    }
    float altitude = max(0.0, (r - 1.0) * GroundRadius);
    vec2 uv = sqrt(clamp(vec2((mu - horizon) / (1.0 - horizon), altitude / AIR_HEIGHT), 0.0, 1.0));
    vec2 size = vec2(textureSize(SolarColumns, 0));
    vec4 packedDepth = textureLod(SolarColumns, (uv * (size - 1.0) + 0.5) / size, 0.0);
    vec2 columns = vec2(dot(packedDepth.rg, vec2(256.0, 1.0)),
                        dot(packedDepth.ba, vec2(256.0, 1.0))) * vec2(600000.0, 250000.0) / 257.0;
    return exp(-(RAYLEIGH * columns.x + MIE_EXTINCTION * columns.y));
}

struct Ray {
    vec3 direction;
    vec3 closest;
    float eye;
    vec3 dx;
    vec3 dy;
};

struct MapSample {
    vec2 uv;
    vec2 dx;
    vec2 dy;
};

vec2 mapGradient(vec3 tangent, vec3 east, vec3 north, float equatorial) {
    return vec2(dot(tangent, east) / (2.0 * PI * equatorial), -dot(tangent, north) / PI);
}

MapSample mapSample(Ray ray, float t, vec3 normal, float radius) {
    mat3 inverseOrient = transpose(Orient);
    vec3 n = inverseOrient * normal;
    float equatorial = max(length(n.xy), 1e-5);
    float longitude = equatorial > 1e-5 ? atan(n.y, n.x) : 0.0;
    vec3 east = vec3(-sin(longitude), cos(longitude), 0.0);
    vec3 north = cross(n, east);
    vec3 q = ray.direction;
    float normalDotRay = dot(normal, q);
    float denominator = normalDotRay < 0.0 ? min(-1e-5, normalDotRay) : max(1e-5, normalDotRay);
    // Differentiate the intersection along the sphere, then project onto the map axes.
    // This is safe in conditional hits and doesn't differentiate across the longitude seam.
    float distance = (t - ray.eye) / radius;
    vec3 dx = inverseOrient * (ray.dx - q * (dot(normal, ray.dx) / denominator)) * distance;
    vec3 dy = inverseOrient * (ray.dy - q * (dot(normal, ray.dy) / denominator)) * distance;
    return MapSample(vec2(0.5 + longitude / (2.0 * PI), 0.5 - atan(n.z, equatorial) / PI),
                     mapGradient(dx, east, north, equatorial), mapGradient(dy, east, north, equatorial));
}

float oceanReflection(vec3 normal, vec3 toViewer, float diffuse) {
    float facing = clamp(dot(normal, toViewer), 0.0, 1.0);
    vec3 halfSum = SunDir + toViewer;
    vec3 halfDirection = halfSum / max(1e-5, length(halfSum));
    float normalHalf = clamp(dot(normal, halfDirection), 0.0, 1.0);
    float cosSquared = normalHalf * normalHalf;
    // Beckmann slopes describe the spread of small waves about the smooth-water reflection.
    // The distribution below absorbs pi, since the diffuse map is scaled the same way.
    // Spread the reflection over more wave slopes so the peak retains ocean detail at low orbit.
    const float roughnessSquared = 0.26 * 0.26;
    float slopeSquared = (1.0 - cosSquared) / max(cosSquared, 1e-5);
    float distribution = exp(-slopeSquared / roughnessSquared)
            / max(roughnessSquared * cosSquared * cosSquared, 1e-6);
    float halfSun = clamp(dot(SunDir, halfDirection), 0.0, 1.0);
    float fresnel = 0.02 + 0.98 * pow(1.0 - halfSun, 5.0);
    // Masking by surrounding waves bounds the grazing-angle reflection.
    float visibility = 0.25 / ((0.85 * facing + 0.15) * (0.85 * diffuse + 0.15));
    // Calibrate the smooth lobe to the diffuse map so grazing glint keeps detail after exposure.
    return 0.5 * distribution * fresnel * visibility;
}

vec3 surface(Ray ray, float t) {
    vec3 normal = normalize(ray.closest + t * ray.direction);
    float diffuse = dot(normal, SunDir);
    if (diffuse <= 0.0) {
        return vec3(0.0);
    }
    MapSample map = mapSample(ray, t, normal, 1.0);
    vec3 albedo = textureGrad(SurfaceMap, map.uv, map.dx, map.dy).rgb;
    float water = textureGrad(WaterMap, map.uv, map.dx, map.dy).r;
    float glint = water > 0.0 ? water * oceanReflection(normal, -ray.direction, diffuse) : 0.0;
    return (albedo + glint) * diffuse * solarLight(normal);
}

vec3 cloud(Ray ray, float t, float radius, vec3 behind) {
    vec3 p = ray.closest + t * ray.direction;
    vec3 normal = normalize(p);
    MapSample map = mapSample(ray, t, normal, radius);
    // A small close-view bias retains texture through an oblique view. Keep normal
    // mip selection for the distant disc, where undersampling would cause shimmer.
    float footprint = mix(1.0, 0.85, smoothstep(0.1, 0.5, RadiusRatio));
    float opacity = textureGrad(CloudMap, map.uv, map.dx * footprint, map.dy * footprint).r;
    // Limit slant opacity and fade the infinitesimal shell at a tangency.
    float slant = abs(dot(normal, ray.direction));
    float alpha = (1.0 - exp(-1.6 * opacity / max(slant, 0.42))) * smoothstep(0.0, 0.012, slant);
    // WORLD-01: the shell has no thickness, so a viewer passing through it would see it jump in one frame
    // from above them to over the ground. Gone at its own height, it changes sides unseen.
    float viewerHeight = (1.0 / RadiusRatio - 1.0) * GroundRadius;
    alpha *= smoothstep(0.0, CLOUD_FADE, abs(viewerHeight - CLOUD_HEIGHT));
    float diffuse = max(0.0, dot(normal, SunDir));
    vec3 lit = diffuse * mix(0.70, 1.03, opacity) * solarLight(p);
    return mix(behind, lit, alpha);
}

vec3 airHalf(Ray ray, float nearT, float farT, vec3 behind, vec2 phase, bool hasSun) {
    // Each half is monotone in altitude. Concentrate samples toward its low end.
    const int STEPS = 10;
    bool lowerIsNear = nearT >= 0.0;
    vec3 transmission = vec3(1.0);
    vec3 scatter = vec3(0.0);
    for (int i = 0; i < STEPS; i++) {
        float u0 = float(i) / float(STEPS);
        float u1 = float(i + 1) / float(STEPS);
        float a = lowerIsNear ? mix(nearT, farT, u0 * u0) : mix(farT, nearT, (1.0 - u0) * (1.0 - u0));
        float b = lowerIsNear ? mix(nearT, farT, u1 * u1) : mix(farT, nearT, (1.0 - u1) * (1.0 - u1));
        vec3 p = ray.closest + (0.5 * (a + b)) * ray.direction;
        float height = max(0.0, (length(p) - 1.0) * GroundRadius);
        float molecules = exp(-height / 8000.0);
        float aerosols = exp(-height / 1200.0);
        vec3 extinction = RAYLEIGH * molecules + MIE_EXTINCTION * aerosols;
        vec3 stepTransmission = exp(-extinction * ((b - a) * GroundRadius));
        if (hasSun) {
            vec3 source = phase.x * RAYLEIGH * molecules + phase.y * MIE_SCATTER * aerosols;
            scatter += transmission * (1.0 - stepTransmission) * (source / extinction) * solarLight(p);
        }
        transmission *= stepTransmission;
    }
    return scatter + transmission * behind;
}

vec3 air(Ray ray, float start, float end, vec3 behind, vec2 phase, bool hasSun) {
    if (start < 0.0 && end > 0.0) {
        behind = airHalf(ray, 0.0, end, behind, phase, hasSun);
        end = 0.0;
    }
    return airHalf(ray, start, end, behind, phase, hasSun);
}

void main() {
    vec3 q = normalize(viewRay);
    vec3 dx = dFdx(q);
    vec3 dy = dFdy(q);
    vec3 behind = texelFetch(Background, ivec2(gl_FragCoord.xy), 0).rgb;

    float forward = dot(q, CentreDir);
    float airRadius = 1.0 + AIR_HEIGHT / GroundRadius;
    // Cross products keep the impact parameter precise even at astronomical distances.
    vec3 perpendicular = cross(q, CentreDir) / RadiusRatio;
    float impact2 = dot(perpendicular, perpendicular);
    float airDiscriminant = airRadius * airRadius - impact2;
    if (airDiscriminant <= 0.0 || (forward <= 0.0 && RadiusRatio * airRadius <= 1.0)) {
        fragColor = vec4(behind, 1.0);
        return;
    }
    Ray ray = Ray(q, cross(q, perpendicular), -forward / RadiusRatio, dx, dy);
    float end = sqrt(airDiscriminant);
    float start = max(ray.eye, -end);
    if (impact2 <= 1.0 && forward > 0.0) {
        end = -sqrt(max(0.0, 1.0 - impact2));
        behind = surface(ray, end); // opaque even when its radiance is zero
    }

    bool hasSun = dot(SunDir, SunDir) > 0.0;
    float mu = dot(q, SunDir);
    const float g = 0.76;
    vec2 phase = vec2(3.0 * (1.0 + mu * mu) / (16.0 * PI),
                      (1.0 - g * g) / (4.0 * PI * pow(1.0 + g * g - 2.0 * g * mu, 1.5)));
    float cloudRadius = 1.0 + CLOUD_HEIGHT / GroundRadius;
    float cloudDiscriminant = cloudRadius * cloudRadius - impact2;
    if (cloudDiscriminant > 0.0) {
        float farCloud = sqrt(cloudDiscriminant);
        if (start < farCloud && farCloud < end) {
            behind = cloud(ray, farCloud, cloudRadius, air(ray, farCloud, end, behind, phase, hasSun));
            end = farCloud;
        }
        float nearCloud = -farCloud;
        if (start < nearCloud && nearCloud < end) {
            behind = cloud(ray, nearCloud, cloudRadius, air(ray, nearCloud, end, behind, phase, hasSun));
            end = nearCloud;
        }
    }
    fragColor = vec4(air(ray, start, end, behind, phase, hasSun), 1.0);
}
