#version 150
#moj_import <spacemod:sky_colour.glsl>

uniform sampler2D SkyImage;
uniform vec3 GlareSun;
uniform float GlareRadius;
uniform float GlareVisibility;
uniform float Exposure;
uniform ivec2 ViewportOrigin;
uniform int EncodeDisplay;

in vec3 viewRay;
out vec4 fragColor;

void main() {
    vec3 light = texelFetch(SkyImage, ivec2(gl_FragCoord.xy) - ViewportOrigin, 0).rgb;
    if (GlareVisibility > 0.0) {
        vec3 q = normalize(viewRay);
        float angle = atan(length(cross(q, GlareSun)), dot(q, GlareSun));
        float fromLimb = max(0.0, angle - GlareRadius);
        float softCore = exp(-fromLimb / 0.005);
        float tail = exp(-fromLimb / 0.026);
        float support = 1.0 - smoothstep(0.065, 0.14, fromLimb);
        light += vec3(1.0, 0.92, 0.78) * (0.8 * softCore + 0.025 * tail) * GlareVisibility * support;
    }
    // Preserve diffuse contrast up to the shoulder and compress only the highlights.
    // A shared scale retains color ratios and maps zero radiance to zero display light.
    vec3 exposed = Exposure * light;
    float peak = max(exposed.r, max(exposed.g, exposed.b));
    const float knee = 0.55;
    float scale = peak <= knee ? 1.0
            : (knee + (1.0 - knee) * (1.0 - exp(-(peak - knee) / (1.0 - knee)))) / peak;
    vec3 display = exposed * scale;
    fragColor = vec4(EncodeDisplay != 0 ? skyDisplay(display) : display, 1.0);
}
