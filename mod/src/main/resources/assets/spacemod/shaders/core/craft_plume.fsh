#version 150

// Glowing gas integrated along the view ray, so the plume has no surfaces or edges to see.
// Everything is in craft-local blocks. The output is light to screen onto what is behind.

in vec4 nearPoint;
in vec4 farPoint;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 BoxMin;
uniform vec3 BoxMax;
uniform vec3 HullHalf;
uniform vec3 Nozzle;
uniform vec3 Axis;
uniform vec4 Shape;   // length, exit radius, spread, intensity
uniform float Engine; // 1 main engine, 0 attitude jet
uniform float Time;   // seconds

out vec4 fragColor;

vec2 slab(vec3 origin, vec3 inverse, vec3 low, vec3 high) {
    vec3 a = (low - origin) * inverse;
    vec3 b = (high - origin) * inverse;
    vec3 near = min(a, b);
    vec3 far = max(a, b);
    return vec2(max(max(near.x, near.y), near.z), min(min(far.x, far.y), far.z));
}

float hash(vec3 p) {
    p = fract(p * 0.3183099 + vec3(0.1, 0.17, 0.13));
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float noise(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x),
                   mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x),
                   mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

void main() {
    vec3 eye = nearPoint.xyz / nearPoint.w;
    vec3 ray = normalize(farPoint.xyz / farPoint.w - eye);
    vec3 inverse = 1.0 / mix(ray, vec3(1e-5), vec3(lessThan(abs(ray), vec3(1e-5))));
    vec2 span = slab(eye, inverse, BoxMin, BoxMax);
    float start = max(span.x, 0.0);
    float end = span.y;
    // The hull is opaque: nothing beyond where the ray enters it can be seen.
    vec2 hull = slab(eye, inverse, -HullHalf, HullHalf);
    if (hull.y > max(hull.x, 0.0) && hull.x > 0.0) {
        end = min(end, hull.x);
    }
    if (end <= start) {
        discard;
    }

    // Hidden by whatever is in front of where the ray enters the volume.
    vec4 entry = ProjMat * ModelViewMat * vec4(eye + ray * start, 1.0);
    gl_FragDepth = clamp(entry.z / entry.w * 0.5 + 0.5, 0.0, 1.0);

    float len = Shape.x;
    float exit = Shape.y;
    float spread = Shape.z;
    int steps = Engine > 0.5 ? 64 : 24;
    float stride = (end - start) / float(steps);
    // A fixed per-pixel offset turns banding between steps into fine grain.
    float t = start + stride * fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));

    float core = 0.0;
    float body = 0.0;
    float halo = 0.0;
    for (int i = 0; i < steps; i++, t += stride) {
        vec3 offset = eye + ray * t - Nozzle;
        float along = dot(offset, Axis);
        if (along < 0.0 || along > len) {
            continue;
        }
        vec3 across = offset - Axis * along;
        float radius = exit + spread * along;
        float q = length(across) / radius;
        float u = along / len;
        // Thins as it widens, and fades smoothly to nothing before the end of the box.
        float thinning = pow(exit / radius, 1.1) * (1.0 - smoothstep(0.45, 1.0, u));
        float ripple = noise(vec3(across * (1.6 / exit) * 0.55) + Axis * (along * 1.4 - Time * 14.0));
        float flow = mix(1.0, 0.55 + 0.9 * ripple, smoothstep(0.03, 0.3, u));

        body += exp(-2.2 * q * q) * thinning * exp(-1.1 * u) * flow;
        halo += exp(-0.8 * q * q) * thinning * exp(-0.6 * u);
        float coreRadius = exit * 0.46 * (1.0 + 0.10 * along);
        float c = length(across) / coreRadius;
        core += exp(-2.2 * c * c) * exp(-along / (0.17 * len)) * (0.93 + 0.14 * ripple);
    }
    // Optical depths, in units of the exit radius so jets and engine share one brightness scale.
    float scale = stride / exit;
    core *= scale;
    body *= scale;
    halo *= scale;

    float flicker = 0.965 + 0.035 * noise(vec3(Time * 23.0, Nozzle.x + Nozzle.y, Nozzle.z));
    vec3 light;
    if (Engine > 0.5) {
        light = vec3(0.82, 0.91, 1.00) * (1.0 - exp(-1.5 * core))
              + vec3(0.28, 0.47, 1.00) * (1.0 - exp(-1.05 * body))
              + vec3(0.24, 0.17, 0.62) * (1.0 - exp(-0.26 * halo));
    } else {
        // Cold gas: neutral white, no engine colour, and much smaller.
        light = vec3(0.90, 0.94, 0.98) * (1.0 - exp(-1.1 * core - 1.0 * body))
              + vec3(0.34, 0.38, 0.45) * (1.0 - exp(-0.45 * halo));
    }
    fragColor = vec4(light * Shape.w * flicker, 1.0);
}
