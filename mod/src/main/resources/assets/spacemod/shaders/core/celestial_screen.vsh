#version 150

in vec3 Position;
uniform mat3 RayFromClip;
out vec3 viewRay;

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0);
    viewRay = RayFromClip * vec3(Position.xy, 1.0);
}
