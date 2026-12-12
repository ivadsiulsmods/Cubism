#version 150

// CubeParams.x is the cube radius and z how far the camera is into orbit. SunDirection is the direction toward the sun.
// CubeFrame column 3 is the camera position in the cube frame.
uniform mat4 CubeFrame;
uniform vec4 CubeParams;
uniform vec3 SunDirection;

in vec4 vertexColor;
in vec3 cubePosition;

out vec4 fragColor;

// The rounded edges of the cube surface have this radius, as in CubeTime.
const float EDGE = 32.0;

void main() {
    float inner = CubeParams.x - EDGE;
    vec3 normal = normalize(cubePosition - clamp(cubePosition, -inner, inner));
    // The day and night of the planet follow the smooth normal. The normal of the face under the pixel, from the
    // slope of the position on the screen, shades the walls and tops of the columns against the sun. Culling leaves
    // only faces toward the camera, so the normal is turned toward it.
    vec3 view = normalize(cubePosition - CubeFrame[3].xyz);
    vec3 faceNormal = normalize(cross(dFdx(cubePosition), dFdy(cubePosition)));
    faceNormal *= -sign(dot(faceNormal, view));
    float planetDay = smoothstep(-0.15, 0.35, dot(normal, SunDirection));
    float faceDay = smoothstep(-0.15, 0.35, dot(faceNormal, SunDirection));
    float day = planetDay * (0.4 + 0.6 * faceDay);
    // The night side keeps a dim blue, as under starlight.
    vec3 color = vertexColor.rgb * mix(vec3(0.07, 0.09, 0.16), vec3(1.0), day);
    // A thin haze of air over the disc, thicker toward the rim, only on the day side.
    float rim = pow(1.0 - clamp(dot(normal, -view), 0.0, 1.0), 3.0);
    color = mix(color, vec3(0.45, 0.65, 1.0) * mix(0.15, 1.0, day), rim * 0.6);
    fragColor = vec4(color, smoothstep(0.0, 0.25, CubeParams.z));
}
