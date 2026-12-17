#version 150
#moj_import <spacemod:sky_colour.glsl>

uniform float StarGain;
in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main() {
    float r = length(texCoord0);
    float fade = 1.0 - smoothstep(0.2, 1.0, r);
    if (fade <= 0.0) {
        discard;
    }
    fragColor = vec4(skyLinear(vertexColor.rgb) * StarGain, vertexColor.a * fade);
}
