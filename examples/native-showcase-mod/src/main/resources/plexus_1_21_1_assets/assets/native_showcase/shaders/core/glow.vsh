#version 150

// Minecraft 1.21.1 core shader: the transforms are plain uniforms, which the program file Plexus Mod Loader writes
// declares (ModelViewMat, ProjMat, ColorModulator, GameTime); there are no #moj_import blocks.
in vec3 Position;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
}