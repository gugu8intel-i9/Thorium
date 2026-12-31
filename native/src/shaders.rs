//! GLSL for Thorium's terrain and depth copy. Each stage is: #version, defines, COMMON, then its body.

pub const COMMON: &str = r#"// Shared by Thorium's terrain shaders. Prepended after the #version line.
uniform ivec3 uCameraBlock;
uniform vec3 uCameraFrac;
uniform int uTime;
uniform float uFadeDuration;

uniform sampler2D uLightmap;
uniform usamplerBuffer uQuads;
uniform isamplerBuffer uPageTable;

layout(std140) uniform Fog {
    vec4 FogColor;
    float FogEnvironmentalStart;
    float FogEnvironmentalEnd;
    float FogRenderDistanceStart;
    float FogRenderDistanceEnd;
    float FogSkyEnd;
    float FogCloudsEnd;
};

vec4 sampleLightmap(ivec2 uv) {
    return texture(uLightmap, clamp((vec2(uv) / 255.0) + 0.5 / 16.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0)));
}

vec4 unpackArgb(uint c) {
    return vec4(float((c >> 16) & 255u), float((c >> 8) & 255u), float(c & 255u), float(c >> 24)) / 255.0;
}

#ifdef THORIUM_VERTEX
#ifdef FLAT
// Flat draws (after Horizon's): the frame's visible ranges as runs of up to 32 quads, one texel each
// (first quad slot in bits 0..26, quads - 1 in bits 27..31). The whole kind is one draw over the
// shared quad indices, so gl_VertexID / 128 names the run and the rest the quad and corner in it.
uniform usamplerBuffer uRuns;
const int RUN_QUADS = 32;

// The pulled vertex for this invocation, or -1 past the end of its run (drawn as nothing).
int pulledVertex() {
    int v = gl_VertexID;
    uint run = texelFetch(uRuns, v >> 7).x;
    int local = (v >> 2) & (RUN_QUADS - 1);
    if (local > int(run >> 27)) return -1;
    return (int(run & 0x7FFFFFFu) + local) * 4 + (v & 3);
}
#else
int pulledVertex() {
    return gl_VertexID;
}
#endif

// Section origin and fade start for the quad data at this texel. Sections start on 256-texel pages and
// every page-table entry holds its section's origin, so one fetch from the vertex index is enough
// (plain GLSL 3.30, no draw ID, and draws may span several sections).
ivec4 sectionInfo(int texel) {
    return texelFetch(uPageTable, texel >> 8);
}
#endif

// Sprite orientation of a grid face: f is the position inside one block's face (0..1).
vec2 spriteTransform(int t, vec2 f) {
    switch (t) {
        case 0: return f;
        case 1: return vec2(f.y, 1.0 - f.x);
        case 2: return 1.0 - f;
        case 3: return vec2(1.0 - f.y, f.x);
        case 4: return vec2(1.0 - f.x, f.y);
        case 5: return f.yx;
        case 6: return vec2(f.x, 1.0 - f.y);
        default: return vec2(1.0 - f.y, 1.0 - f.x);
    }
}

#ifdef THORIUM_VERTEX
float vertexFog(float d, float start, float end) {
    return clamp((d - start) / max(end - start, 1e-4), 0.0, 1.0);
}
#endif

float sectionVisibility(int fadeStart);

#ifdef THORIUM_VERTEX
#ifdef SKY_FOG
out float vBack;
#endif

// How much of the surface colour survives fade-in and fog. With SKY_FOG, vBack is the share of the sky picture
// behind the pixel, and fog colour fills the rest (26.4's improved fog, solved for the three weights).
float fogKeep(vec3 pos, int fadeStart) {
    float distance = length(pos);
    float visible = mix(1.0, sectionVisibility(fadeStart), clamp((distance - 16.0) / 16.0, 0.0, 1.0));
    float environment = vertexFog(distance, FogEnvironmentalStart, FogEnvironmentalEnd);
    float edge = vertexFog(max(length(pos.xz), abs(pos.y)), FogRenderDistanceStart, FogRenderDistanceEnd);
    float fog = max(environment, edge);
#ifdef SKY_FOG
    vBack = 1.0 - visible + visible * fog * max(smoothstep(0.9, 1.0, environment), edge);
#endif
    return visible * (1.0 - fog);
}
#endif

float sectionVisibility(int fadeStart) {
    if (uFadeDuration <= 0.0) return 1.0;
    return clamp(float(uTime - fadeStart) / uFadeDuration, 0.0, 1.0);
}
"#;

pub const VERTEX_COMMON: &str = r#"layout(std140) uniform Projection { mat4 ProjMat; };
uniform mat4 uView;
"#;

pub const GRID_VSH: &str = r#"// Grid quads: block-aligned faces, possibly merged, pulled from the quad buffer (one 16-byte texel per quad).
// The quad names a material; texture rectangle and colour come from the material table in VRAM.
uniform samplerBuffer uMaterials;

const float AO_BRIGHTNESS[4] = float[](0.45, 0.6, 0.8, 1.0);

#ifdef UNIT_FACES
// One quad per block face: the atlas position is exact per corner, so the fragment stage is a plain lookup.
out vec2 vUv;
#else
out vec2 vFaceUv;
flat out vec4 vSprite;
#endif
out vec4 vColor;
out float vFog;

const vec3 UAX[6] = vec3[](vec3(1,0,0), vec3(0,0,1), vec3(0,1,0), vec3(1,0,0), vec3(0,0,1), vec3(0,1,0));
const vec3 VAX[6] = vec3[](vec3(0,0,1), vec3(1,0,0), vec3(1,0,0), vec3(0,1,0), vec3(0,1,0), vec3(0,0,1));
const vec3 NAX[6] = vec3[](vec3(0,1,0), vec3(0,1,0), vec3(0,0,1), vec3(0,0,1), vec3(1,0,0), vec3(1,0,0));

vec2 canonical(int dir, vec3 p) {
    if (dir == 0) return vec2(p.x, 1.0 - p.z);
    if (dir == 1) return vec2(p.x, p.z);
    if (dir == 2) return vec2(1.0 - p.x, 1.0 - p.y);
    if (dir == 3) return vec2(p.x, 1.0 - p.y);
    if (dir == 4) return vec2(p.z, 1.0 - p.y);
    return vec2(1.0 - p.z, 1.0 - p.y);
}

void main() {
    int vid = pulledVertex();
    int quad = vid >> 2;
    int corner = vid & 3;
    uvec4 a = texelFetch(uQuads, max(quad, 0));
    uint h = a.x;
    if (vid < 0 || ((h >> 27) & 1u) != 0u) {
        // Padding quad: collapse to a point outside the view so it produces no fragments.
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        vColor = vec4(0.0);
#ifdef UNIT_FACES
        vUv = vec2(0.0);
#else
        vFaceUv = vec2(0.0);
        vSprite = vec4(0.0);
#endif
        vFog = 1.0;
#ifdef SKY_FOG
        vBack = 0.0;
#endif
        return;
    }
    if (((h >> 26) & 1u) != 0u) {
        corner = (corner + 1) & 3;
    }
    vec3 block = vec3(float(h & 15u), float((h >> 4) & 15u), float((h >> 8) & 15u));
    int dir = int((h >> 12) & 7u);
    float w = float(((h >> 15) & 15u) + 1u);
    float hh = float(((h >> 19) & 15u) + 1u);
    float cu = (corner == 1 || corner == 2) ? w : 0.0;
    float cv = corner >= 2 ? hh : 0.0;
    vec3 local = block + ((dir & 1) == 1 ? NAX[dir] : vec3(0.0)) + UAX[dir] * cu + VAX[dir] * cv;

    ivec4 section = sectionInfo(quad);
    vec3 pos = vec3(section.xyz - uCameraBlock) + local - uCameraFrac;
    gl_Position = uView * vec4(pos, 1.0); // uView: projection x view, combined on the CPU

    uint lightPair = corner < 2 ? a.z : a.w;
    uint light = (corner & 1) == 0 ? (lightPair & 0xFFFFu) : (lightPair >> 16);
    int material = int(a.y & 0xFFFFFFu) * 2;
    float ao = AO_BRIGHTNESS[(a.y >> (24u + 2u * uint(corner))) & 3u];
    vec3 color = texelFetch(uMaterials, material + 1).rgb * ao;
    vColor = vec4(color, 1.0) * sampleLightmap(ivec2(int(light & 255u), int(light >> 8)));
#ifdef UNIT_FACES
    vec4 sprite = texelFetch(uMaterials, material);
    vUv = sprite.xy + spriteTransform(int((h >> 23) & 7u), canonical(dir, local - block)) * (sprite.zw - sprite.xy);
#else
    // The sprite's rotation is folded into the face coordinates here (it is affine), so pixels only need fract().
    vFaceUv = spriteTransform(int((h >> 23) & 7u), canonical(dir, local));
    vSprite = texelFetch(uMaterials, material);
#endif
    vFog = fogKeep(pos, section.w);
}
"#;

pub const FREE_VSH: &str = r#"// Free quads: arbitrary vertices pulled from the quad buffer (1 texel per vertex).
out vec2 vUv;
out vec4 vColor;
out float vFog;

vec3 localPos(uvec4 v) {
    return vec3(float(v.x & 0xFFFFu), float(v.x >> 16), float(v.y & 0xFFFFu)) * (1.0 / 2048.0) - 8.0;
}

void main() {
    int vid = pulledVertex();
    if (vid < 0) {
        // Past the end of a flat run: a point outside the view, no fragments.
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        vUv = vec2(0.0);
        vColor = vec4(0.0);
        vFog = 1.0;
#ifdef SKY_FOG
        vBack = 0.0;
#endif
        return;
    }
    uvec4 v = texelFetch(uQuads, vid);
    ivec4 section = sectionInfo(vid);
    vec3 origin = vec3(section.xyz - uCameraBlock) - uCameraFrac;
    bool twoSided = (v.z >> 24) == 0xFEu;
    if (twoSided) {
        // Two-sided quads (fluid surfaces) are stored once. If this one faces away from the camera, read
        // its corners in reverse order: the winding flips and it passes back-face culling from that side too.
        int base = vid & ~3;
        vec3 p0 = origin + localPos(texelFetch(uQuads, base));
        vec3 p1 = origin + localPos(texelFetch(uQuads, base + 1));
        vec3 p2 = origin + localPos(texelFetch(uQuads, base + 2));
        if (dot(cross(p1 - p0, p2 - p0), -p0) < 0.0) {
            vid = base + (3 - (vid & 3));
            v = texelFetch(uQuads, vid);
        }
    }
    vec3 local = localPos(v);
    uint light = v.y >> 16;
    vec3 pos = origin + local;
    gl_Position = uView * vec4(pos, 1.0); // uView: projection x view, combined on the CPU
    vColor = unpackArgb(v.z) * sampleLightmap(ivec2(int(light & 255u), int(light >> 8)));
    if (twoSided) {
        vColor.a = 1.0;
    }
    vUv = vec2(float(v.w & 0xFFFFu), float(v.w >> 16)) / 65535.0;
    vFog = fogKeep(pos, section.w);
}
"#;

pub const ATTR_VSH: &str = r#"// Tier C: plain vertex arrays (see VertexMirror.java). Apple's older drivers run vertex pulling on the
// processor; ordinary vertex attributes run on the graphics card.
layout(location = 0) in uvec4 aVertex;   // free-quad texel: position, light, colour, atlas position
layout(location = 1) in ivec4 aSection;  // section origin (blocks) and fade start

out vec2 vUv;
out vec4 vColor;
out float vFog;
flat out int vTwoSided;

void main() {
    vec3 local = vec3(float(aVertex.x & 0xFFFFu), float(aVertex.x >> 16), float(aVertex.y & 0xFFFFu)) * (1.0 / 2048.0) - 8.0;
    vec3 pos = vec3(aSection.xyz - uCameraBlock) - uCameraFrac + local;
    gl_Position = uView * vec4(pos, 1.0); // uView: projection x view, combined on the CPU
    uint light = aVertex.y >> 16;
    vColor = unpackArgb(aVertex.z) * sampleLightmap(ivec2(int(light & 255u), int(light >> 8)));
    // Fluid surfaces are stored once and seen from both sides (back-face culling is off for these draws).
    vTwoSided = (aVertex.z >> 24) == 0xFEu ? 1 : 0;
    if (vTwoSided == 1) {
        vColor.a = 1.0;
    }
    vUv = vec2(float(aVertex.w & 0xFFFFu), float(aVertex.w >> 16)) / 65535.0;
    vFog = fogKeep(pos, aSection.w);
}
"#;

pub const TERRAIN_FSH: &str = r#"// Fragment stage for both quad kinds. GRID repeats the sprite across merged faces without
// letting mip selection jump at the seams between repeats.
uniform sampler2D uAtlas;
uniform vec2 uAtlasSize;
uniform vec2 uPixelSize; // 1 / uAtlasSize
// 1 = sample at an explicit mip level instead of with gradients (cheaper on some older GPUs; no anisotropy).
uniform int uSampleMode;

#if defined(GRID) && !defined(UNIT_FACES)
#define MERGED_GRID
in vec2 vFaceUv;
flat in vec4 vSprite;
#else
in vec2 vUv;
#endif
in vec4 vColor;
in float vFog;
#ifdef SKY_FOG
uniform sampler2D uSky;
in float vBack;
#endif
#ifdef WATER_MASK
uniform sampler2D uWaterMask;
#endif

out vec4 fragColor;
#ifdef ATTR_TWO_SIDED
// Tier C plain vertices, drawn without back-face culling: only fluid surfaces may show their back.
flat in int vTwoSided;
#endif

vec4 sampleGrad(vec2 uv, vec2 du, vec2 dv) {
#ifdef SAMPLE_LOD
    {
        vec2 texels = uAtlasSize;
        float rho = max(length(du * texels), length(dv * texels));
        return textureLod(uAtlas, uv, max(0.0, log2(max(rho, 1e-8))));
    }
#else
    return textureGrad(uAtlas, uv, du, dv);
#endif
}

vec4 sampleNearest(vec2 uv, vec2 pixelSize, vec2 du, vec2 dv) {
    vec2 texelScreenSize = sqrt(du * du + dv * dv);
    vec2 uvTexelCoords = uv / pixelSize;
    vec2 texelCenter = round(uvTexelCoords) - 0.5;
    vec2 texelOffset = uvTexelCoords - texelCenter;
    texelOffset = (texelOffset - 0.5) * pixelSize / max(texelScreenSize, vec2(1e-8)) + 0.5;
    texelOffset = clamp(texelOffset, 0.0, 1.0);
    return sampleGrad((texelCenter + texelOffset) * pixelSize, du, dv);
}

// Everything is compared as squares: old cards do one root, division or logarithm at a time, and this needs three
// where the plain way needs sixteen. Same picture.
vec4 sampleRgss(vec2 uv, vec2 du, vec2 dv) {
    float scale = max(uAtlasSize.x, uAtlasSize.y);
    scale *= scale;
    vec2 texelScreen = du * du + dv * dv;
    float size = max(texelScreen.x, texelScreen.y) * scale; // texels per pixel, squared
    float duTexels = dot(du, du) * scale;
    float dvTexels = dot(dv, dv) * scale;
    // Each pixel only pays for the lookups it shows: one up close, four in the distance, both only in the narrow
    // band between.
    vec4 near = vec4(0.0);
    if (size < 4.0) {
        vec2 texel = uv * uAtlasSize;
        vec2 center = round(texel) - 0.5;
        vec2 offset = (texel - center - 0.5) * inversesqrt(max(texelScreen * uAtlasSize * uAtlasSize, vec2(1e-10))) + 0.5;
        float lod = max(0.0, 0.5 * log2(max(max(duTexels, dvTexels), 1e-10)));
        near = textureLod(uAtlas, (center + clamp(offset, 0.0, 1.0)) * uPixelSize, lod);
        if (size <= 1.0) {
            return near;
        }
    }
    float area = duTexels * dvTexels;
    vec4 far;
    if (area >= 16.0) {
        // The four points lie within a fifth of a texel of the middle at this size and cancel out: one shows the same.
        far = textureLod(uAtlas, uv, 0.25 * log2(area));
    } else {
        // The sampler blends the two mip levels itself, so one lookup per sample point is enough.
        float mip = max(0.0, 0.25 * log2(max(area, 1e-10)));
        far = textureLod(uAtlas, uv + vec2(0.125, 0.375) * uPixelSize, mip);
        far += textureLod(uAtlas, uv + vec2(-0.125, -0.375) * uPixelSize, mip);
        far += textureLod(uAtlas, uv + vec2(0.375, -0.125) * uPixelSize, mip);
        far += textureLod(uAtlas, uv + vec2(-0.375, 0.125) * uPixelSize, mip);
        far *= 0.25;
    }
    if (size >= 4.0) {
        return far;
    }
    float t = sqrt(size) - 1.0;
    return mix(near, far, t * t * (3.0 - 2.0 * t));
}

float linearFog(float d, float start, float end) {
    if (d <= start) return 0.0;
    if (d >= end) return 1.0;
    return (d - start) / (end - start);
}

void main() {
#ifdef ATTR_TWO_SIDED
    if (!gl_FrontFacing && vTwoSided == 0) {
        discard;
    }
#endif
#ifdef MERGED_GRID
    vec2 size = vSprite.zw - vSprite.xy;
    vec2 uv = vSprite.xy + fract(vFaceUv) * size;
    vec2 du = dFdx(vFaceUv) * size;
    vec2 dv = dFdy(vFaceUv) * size;
#else
    vec2 uv = vUv;
    vec2 du = dFdx(uv);
    vec2 dv = dFdy(uv);
#endif
#ifdef FAST_SAMPLING
    // Hardware filtering (nearest texels, blended mip levels): one fetch instead of the filtering math below.
#if defined(MERGED_GRID) && !defined(SAMPLE_LOD)
    // The repeat is chosen once for each 2x2 block of pixels, at its middle, so the coordinates run on smoothly
    // inside the block and the GPU picks the right mip level itself: a plain lookup, much cheaper than one with
    // gradients. The clamp keeps pixels just past the repeat's edge inside the sprite.
    vec2 toMiddle = 0.5 - mod(floor(gl_FragCoord.xy), 2.0);
    vec2 tile = floor(vFaceUv + dFdx(vFaceUv) * toMiddle.x + dFdy(vFaceUv) * toMiddle.y);
    vec4 color = texture(uAtlas, vSprite.xy + clamp(vFaceUv - tile, 0.001, 0.999) * size) * vColor;
#elif defined(MERGED_GRID)
    vec4 color = sampleGrad(uv, du, dv) * vColor;
#else
    // Per-vertex coordinates: the GPU's own derivatives are exact, so the plain lookup is enough.
#ifdef SAMPLE_LOD
    vec4 color = sampleGrad(uv, du, dv) * vColor;
#else
    vec4 color = texture(uAtlas, uv) * vColor;
#endif
#endif
#else
#ifdef RGSS
    vec4 color = sampleRgss(uv, du, dv) * vColor;
#else
    vec4 color = sampleNearest(uv, uPixelSize, du, dv) * vColor;
#endif
#endif
#ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) {
        discard;
    }
#endif
#ifdef WATER_MASK
    if (gl_FragCoord.z <= texelFetch(uWaterMask, ivec2(gl_FragCoord.xy), 0).r) {
        discard; // inside a boat
    }
#endif
    // vFog: how much of the surface colour survives fade-in and fog (worked out per corner).
#ifdef SKY_FOG
    vec3 rgb = color.rgb * vFog + FogColor.rgb * max(1.0 - vFog - vBack, 0.0);
    if (vBack > 0.001) {
        rgb += texelFetch(uSky, ivec2(gl_FragCoord.xy), 0).rgb * vBack;
    }
    fragColor = vec4(rgb, color.a);
#else
    fragColor = vec4(mix(FogColor.rgb, color.rgb, vFog), color.a);
#endif
}
"#;

pub const HIZ_VSH: &str = r#"out vec2 texCoord;
void main() {
    vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    texCoord = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"#;

pub const HIZ_FSH: &str = r#"uniform sampler2D Depth;
uniform ivec2 SourceSize;
// TILE: how many pixels each way one texel stands for. A constant, so old cards run no loop.
// The float's bits as four bytes, read back as BGRA / UNSIGNED_INT_8_8_8_8_REV: the one readback format Apple's
// older drivers copy without converting on the processor. The packed 32-bit value is exactly the float's bits.
out vec4 depthBytes;
void main() {
    ivec2 origin = ivec2(gl_FragCoord.xy) * TILE;
    float result = 1.0;
    for (int y = 0; y < TILE; y++) {
        for (int x = 0; x < TILE; x++) {
            ivec2 p = min(origin + ivec2(x, y), SourceSize - 1);
            result = min(result, texelFetch(Depth, p, 0).r);
        }
    }
    uint bits = floatBitsToUint(result);
    depthBytes = vec4(float((bits >> 16) & 255u), float((bits >> 8) & 255u), float(bits & 255u), float(bits >> 24)) / 255.0;
}
"#;

pub const ATTR_GRID_VSH: &str = r#"// Tier C block faces as plain vertices (32 bytes). Merged faces repeat their texture: the fragment stage
// tiles the sprite with fract() of the face position, like the pulled grid path.
layout(location = 0) in uvec4 aVertex;   // position | light, colour, face position | transform, sprite min
layout(location = 1) in ivec4 aPacked;   // section x | y << 22, section z, fade start, sprite max

#ifdef UNIT_FACES
out vec2 vUv;
#else
out vec2 vFaceUv;
flat out vec4 vSprite;
#endif
out vec4 vColor;
out float vFog;

void main() {
    uint p = aVertex.x;
    vec3 local = vec3(float(p & 31u), float((p >> 5) & 31u), float((p >> 10) & 31u));
    ivec3 origin = ivec3((aPacked.x << 10) >> 6, (aPacked.x >> 22) << 4, (aPacked.y << 10) >> 6);
    uint spriteMax = uint(aPacked.w);
    vec3 pos = vec3(origin - uCameraBlock) - uCameraFrac + local;
    gl_Position = uView * vec4(pos, 1.0); // uView: projection x view, combined on the CPU
    uint light = p >> 16;
    vColor = unpackArgb(aVertex.y) * sampleLightmap(ivec2(int(light & 255u), int(light >> 8)));
    int face = int(aVertex.z);
    vec2 faceUv = vec2(float((face << 24) >> 24), float((face << 16) >> 24));
    vec4 sprite = vec4(float(aVertex.w & 0xFFFFu), float(aVertex.w >> 16), float(spriteMax & 0xFFFFu), float(spriteMax >> 16)) / 65535.0;
    // faceUv already has the sprite's rotation applied (done once when the vertices were built).
#ifdef UNIT_FACES
    // One block face: the corner's atlas position is exact, so the fragment stage does a plain lookup.
    vUv = sprite.xy + faceUv * (sprite.zw - sprite.xy);
#else
    vFaceUv = faceUv;
    vSprite = sprite;
#endif
    vFog = fogKeep(pos, aPacked.z);
}
"#;
