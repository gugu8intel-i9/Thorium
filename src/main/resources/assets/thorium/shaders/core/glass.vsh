#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;

layout(location = 0) out vec4 tint;
layout(location = 1) out vec2 at;
layout(location = 2) flat out vec2 halfSize;
layout(location = 3) flat out ivec2 radiusAndKind;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    tint = Color;
    at = UV0;
    halfSize = vec2(UV1) * 0.5;
    radiusAndKind = UV2;
}
