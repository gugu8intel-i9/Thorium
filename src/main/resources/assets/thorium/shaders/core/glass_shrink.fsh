#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// Four smooth samples cover a block of 4x4 pixels.
void main() {
    vec2 step = 1.0 / vec2(textureSize(Sampler0, 0));
    vec3 sum = texture(Sampler0, texCoord + step).rgb + texture(Sampler0, texCoord - step).rgb
        + texture(Sampler0, texCoord + vec2(step.x, -step.y)).rgb + texture(Sampler0, texCoord - vec2(step.x, -step.y)).rgb;
    fragColor = vec4(sum * 0.25, 1.0);
}
