#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform vec3 SunDir; // unit direction from the body to the Sun
uniform float Unlit; // 1 for the Sun, which is not shaded

in vec2 texCoord0;
in vec3 normal;

out vec4 fragColor;

void main() {
    vec3 colour = texture(Sampler0, texCoord0).rgb;
    float lit = max(dot(normalize(normal), SunDir), 0.0);
    float shade = mix(0.03 + 0.97 * lit, 1.0, Unlit);
    fragColor = vec4(colour * shade, 1.0) * ColorModulator;
}
