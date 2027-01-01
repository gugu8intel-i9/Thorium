#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// The blurred picture behind the glass.
uniform sampler2D Sampler0;

layout(location = 0) in vec4 tint;
layout(location = 1) in vec2 at; // from the middle of the shape, y down
layout(location = 2) flat in vec2 halfSize;
layout(location = 3) flat in ivec2 radiusAndKind;

layout(location = 0) out vec4 fragColor;

const int GLASS = 0;
const int PLAIN_GLASS = 1;
const int CARD = 2;
const int FLAT = 3;
const int RING = 4;
const int THICK_GLASS = 5;

vec3 behind(vec2 uv) {
    vec2 step = 0.75 / vec2(textureSize(Sampler0, 0));
    return 0.25 * (texture(Sampler0, uv + step).rgb + texture(Sampler0, uv - step).rgb
        + texture(Sampler0, uv + vec2(step.x, -step.y)).rgb + texture(Sampler0, uv - vec2(step.x, -step.y)).rgb);
}

// A wider blur, for big panes with text all over them.
vec3 farBehind(vec2 uv) {
    vec2 step = 1.0 / vec2(textureSize(Sampler0, 0));
    vec3 sum = texture(Sampler0, uv).rgb;
    for (int i = 0; i < 6; i++) {
        float turn = float(i) * 1.0471976;
        vec2 to = vec2(cos(turn), sin(turn));
        sum += texture(Sampler0, uv + to * 1.6 * step).rgb + texture(Sampler0, uv + vec2(-to.y, to.x) * 3.4 * step).rgb;
    }
    return sum / 13.0;
}

void main() {
    float radius = float(radiusAndKind.x);
    int kind = radiusAndKind.y & 7;
    float shown = 1.0 - float(radiusAndKind.y >> 3) / 127.0;
    // How much of the shape's own units one pixel covers.
    vec2 perPixel = vec2(dFdx(at.x), dFdy(at.y));
    float pixel = abs(perPixel.x);

    vec2 corner = abs(at) - halfSize + radius;
    float outside = min(max(corner.x, corner.y), 0.0) + length(max(corner, 0.0)) - radius;
    if (kind == RING) {
        outside = abs(outside + 0.5) - 0.5;
    }
    float cover = clamp(0.5 - outside / pixel, 0.0, 1.0);
    if (kind == FLAT || kind == RING) {
        if (cover * tint.a <= 0.0) {
            discard;
        }
        fragColor = vec4(tint.rgb, tint.a * cover);
        return;
    }

    // Which way is out: the nearest edge, or away from the corner's middle.
    vec2 away = max(corner, 0.0);
    vec2 normal = length(away) > 0.001 ? normalize(away) : (corner.x > corner.y ? vec2(1.0, 0.0) : vec2(0.0, 1.0));
    normal *= vec2(at.x < 0.0 ? -1.0 : 1.0, at.y < 0.0 ? -1.0 : 1.0);
    // Light falls in from the top left and leaves at the bottom right.
    float facing = dot(normal, vec2(-0.55, -0.835));
    float light = 0.25 + 0.75 * (facing > 0.0 ? facing * facing : 0.55 * facing * facing);
    float rim = light * clamp(1.0 - abs(outside + 0.45) / 0.55, 0.0, 1.0);

    if (kind == CARD) {
        float alpha = tint.a + rim * 0.22;
        fragColor = vec4(mix(tint.rgb, vec3(1.0), rim * 0.22 / max(alpha, 0.001)), alpha * cover);
        return;
    }

    float bevel = min(5.0, min(halfSize.x, halfSize.y));
    float slope = clamp(1.0 + outside / bevel, 0.0, 1.0);
    vec3 glass = tint.rgb;
    float alpha = 1.0;
    if (kind != PLAIN_GLASS) {
        // The rounded edge bends what is behind it, like a thick piece of glass.
        vec2 bend = -normal * slope * slope * slope * 9.0 / perPixel;
        vec2 uv = (gl_FragCoord.xy + bend) / ScreenSize;
        glass = kind == THICK_GLASS ? farBehind(uv) : behind(uv);
        glass = max(mix(vec3(dot(glass, vec3(0.299, 0.587, 0.114))), glass, 1.35), 0.0);
        glass = mix(glass, tint.rgb, tint.a);
    } else {
        alpha = max(tint.a, 0.45);
    }
    // A faint sheen from the top, a brighter edge.
    glass += 0.07 * clamp(0.5 - at.y / (2.0 * halfSize.y), 0.0, 1.0) + 0.10 * slope * slope * max(facing, 0.0);
    glass = mix(glass, vec3(1.0), rim * 0.75);

    float gap = max(length(max(abs(at - vec2(0.0, 1.0)) - halfSize + radius, 0.0)) - radius, 0.0);
    float shadow = 0.20 * pow(clamp(1.0 - gap / 4.0, 0.0, 1.0), 2.0) * (1.0 - cover);
    alpha = alpha * cover + shadow;
    if (alpha * shown <= 0.003) {
        discard;
    }
    fragColor = vec4(glass * (alpha - shadow) / alpha, alpha * shown);
}
