#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// A wide blur, made once for the whole pane instead of for each of its pixels.
void main() {
    vec2 step = 1.0 / vec2(textureSize(Sampler0, 0));
    vec3 sum = texture(Sampler0, texCoord).rgb;
    for (int i = 0; i < 6; i++) {
        float turn = float(i) * 1.0471976;
        vec2 to = vec2(cos(turn), sin(turn));
        sum += texture(Sampler0, texCoord + to * 1.6 * step).rgb
            + texture(Sampler0, texCoord + vec2(-to.y, to.x) * 3.4 * step).rgb;
    }
    fragColor = vec4(sum / 13.0, 1.0);
}
