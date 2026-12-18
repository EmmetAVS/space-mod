#version 150

// A unit square stretched over the screen rectangle the plume can appear in. Proxy geometry would
// have to be clipped when the camera is close; this never is.
in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 ScreenRect; // low x, low y, high x, high y in normalized device coordinates

// The view ray's ends in craft-local coordinates about the craft's centre, homogeneous.
out vec4 nearPoint;
out vec4 farPoint;

void main() {
    vec2 at = mix(ScreenRect.xy, ScreenRect.zw, Position.xy);
    mat4 localFromClip = inverse(ProjMat * ModelViewMat);
    nearPoint = localFromClip * vec4(at, -1.0, 1.0);
    farPoint = localFromClip * vec4(at, 0.0, 1.0);
    gl_Position = vec4(at, 0.0, 1.0);
}
