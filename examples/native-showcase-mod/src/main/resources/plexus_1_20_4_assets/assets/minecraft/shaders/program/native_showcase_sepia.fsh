#version 150

uniform sampler2D DiffuseSampler;

uniform float Amount;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec4 color = texture(DiffuseSampler, texCoord);
    vec3 sepia = vec3(
        dot(color.rgb, vec3(0.393, 0.769, 0.189)),
        dot(color.rgb, vec3(0.349, 0.686, 0.168)),
        dot(color.rgb, vec3(0.272, 0.534, 0.131)));
    fragColor = vec4(mix(color.rgb, min(sepia, vec3(1.0)), Amount), 1.0);
}