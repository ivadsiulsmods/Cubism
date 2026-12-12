#version 150

// The position is in the cube frame, from the center of the cube. CubeFrame is set by CubeSky as for the air: columns
// 0-2 turn the camera face frame into the cube frame, and column 3 is the camera position in the cube frame.
in vec3 Position;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 CubeFrame;
uniform int ClearDepth;

out vec4 vertexColor;
out vec3 cubePosition;

void main() {
    vec3 direction = transpose(mat3(CubeFrame)) * (Position - CubeFrame[3].xyz);
    // Each vertex goes to a fixed distance along its view ray, inside the clip range. The picture on the screen is the same.
    gl_Position = ProjMat * ModelViewMat * vec4(normalize(direction) * 40.0, 1.0);
    if (ClearDepth != 0) {
        // The depth of open sky.
        gl_Position.z = gl_Position.w;
    } else {
        // The depth of the real position, just in front of the far end of the depth range, in a band so thin that all
        // terrain stands in front of the planet. As 1 over the view depth it runs evenly over each triangle on the
        // screen. The vertex lies at 40 / length of the way along its ray, so its w is that much of the real view depth.
        gl_Position.z = gl_Position.w - 0.4 / length(direction);
    }
    vertexColor = Color;
    cubePosition = Position;
}
