#version 150

// Every sky vertex is a direction from the viewer (w = 0, a point at infinity): the body is the
// real sphere scaled by 1/distance about the viewer, so no astronomical distance reaches the card
// and the translation in the projection matrix (view bobbing) has no effect (REND-04 R3).

in vec3 Position; // unit normal of the body's sphere, in native axes
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 CentreDir;    // unit direction to the body's centre
uniform float RadiusRatio; // radius / distance, below 1
uniform mat3 Orient;       // turns the mesh to the body's current map orientation

out vec2 texCoord0;
out vec3 normal;

void main() {
    vec3 surface = Orient * Position;
    vec3 dir = CentreDir + RadiusRatio * surface;
    gl_Position = ProjMat * ModelViewMat * vec4(dir, 0.0);
    // A constant depth: nothing is clipped by a near or far plane. The near clip then falls at
    // w = 0.001, which is 89.99 degrees off the view axis and never on screen.
    gl_Position.z = 0.001;
    texCoord0 = UV0;
    normal = surface;
}
