#version 150
#moj_import <spacemod:sky_colour.glsl>

uniform sampler2D SkyImage;
uniform vec3 GlareSun;
uniform float GlareRadius;
uniform float GlareVisibility;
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
    // Fixed exposure and a black-preserving shoulder. Using the peak channel keeps hues in gamut.
    vec3 exposed = 1.65 * light;
    vec3 display = exposed / (1.0 + max(exposed.r, max(exposed.g, exposed.b)));
    fragColor = vec4(EncodeDisplay != 0 ? skyDisplay(display) : display, 1.0);
}
