#version 150
#moj_import <spacemod:sky_colour.glsl>

uniform sampler2D SurfaceMap;
uniform vec3 SunDir; // unit direction from the body to the Sun
uniform float Unlit; // 1 for the Sun, which is not shaded

in vec2 texCoord0;
in vec3 normal;

out vec4 fragColor;

void main() {
    float lit = max(dot(normalize(normal), SunDir), 0.0);
    vec3 surface = skyLinear(texture(SurfaceMap, texCoord0).rgb) * lit;
    fragColor = vec4(mix(surface, vec3(40.0), Unlit), 1.0);
}
