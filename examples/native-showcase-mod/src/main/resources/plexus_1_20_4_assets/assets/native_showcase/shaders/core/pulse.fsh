#version 150

uniform vec4 ColorModulator;

// The mod's own values, declared by name in the order NativeShowcaseClient lists them; 1.20.4 has no ModUniforms block.
uniform float Strength;
uniform vec4 Tint;

uniform sampler2D Sampler0;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor * Tint;
    if (color.a == 0.0) {
        discard;
    }
    fragColor = vec4(color.rgb * Strength, color.a) * ColorModulator;
}