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
// The quad names a material; its tile and colour come from the material table in VRAM.
uniform samplerBuffer uMaterials;

const float AO_BRIGHTNESS[4] = float[](0.45, 0.6, 0.8, 1.0);

out vec2 vFaceUv;
flat out float vTile;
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
        vFaceUv = vec2(0.0);
        vTile = 0.0;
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
    int material = int(a.y & 0xFFFFFFu);
    float ao = AO_BRIGHTNESS[(a.y >> (24u + 2u * uint(corner))) & 3u];
    vec4 look = texelFetch(uMaterials, material);
    vColor = vec4(look.rgb * ao, 1.0) * sampleLightmap(ivec2(int(light & 255u), int(light >> 8)));
    // The texture's rotation is folded into the face coordinates here; the tile repeats by itself.
    vFaceUv = spriteTransform(int((h >> 23) & 7u), canonical(dir, local));
    vTile = look.a;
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

pub const ATTR_COMMON: &str = r#"// Tier C: plain vertex arrays (see mirror.rs). Apple's older drivers run vertex pulling on the processor;
// ordinary vertex attributes run on the graphics card.

// Where a section is from the camera's block. Its x and z are kept modulo 128 sections: the nearest one is meant.
vec3 sectionOffset(uint s) {
    ivec3 camera = uCameraBlock >> 4;
    ivec2 flat2 = ((ivec2(int(s & 127u), int((s >> 7) & 127u)) - camera.xz + 64) & 127) - 64;
    ivec3 sections = ivec3(flat2.x, (int(s << 10) >> 24) - camera.y, flat2.y);
    return vec3(sections * 16 - (uCameraBlock & 15));
}
"#;

pub const ATTR_VSH: &str = r#"layout(location = 0) in uvec4 aVertex;   // free-quad texel: position, light, colour, atlas position
layout(location = 1) in uvec2 aSection;  // section, fade start

out vec2 vUv;
out vec4 vColor;
out float vFog;
flat out int vTwoSided;

void main() {
    vec3 local = vec3(float(aVertex.x & 0xFFFFu), float(aVertex.x >> 16), float(aVertex.y & 0xFFFFu)) * (1.0 / 2048.0) - 8.0;
    vec3 pos = sectionOffset(aSection.x) - uCameraFrac + local;
    gl_Position = uView * vec4(pos, 1.0); // uView: projection x view, combined on the CPU
    uint light = aVertex.y >> 16;
    vColor = unpackArgb(aVertex.z) * sampleLightmap(ivec2(int(light & 255u), int(light >> 8)));
    // Fluid surfaces are stored once and seen from both sides (back-face culling is off for these draws).
    vTwoSided = (aVertex.z >> 24) == 0xFEu ? 1 : 0;
    if (vTwoSided == 1) {
        vColor.a = 1.0;
    }
    vUv = vec2(float(aVertex.w & 0xFFFFu), float(aVertex.w >> 16)) / 65535.0;
    vFog = fogKeep(pos, int(aSection.y));
}
"#;

pub const TERRAIN_FSH: &str = r#"// Fragment stage for both quad kinds. Block faces (GRID) look their texture up in a stack of tiles that repeat by
// themselves; the rest use Minecraft's atlas.
#ifdef GRID
uniform sampler2DArray uTiles;
uniform float uTileSize;
in vec2 vFaceUv;
flat in float vTile;
#define TEXELS (vFaceUv * uTileSize)
#define LOOK_TEXEL(at, lod) textureLod(uTiles, vec3((at) / uTileSize, vTile), lod)
#define LOOK_GRAD(at, dx, dy) textureGrad(uTiles, vec3((at) / uTileSize, vTile), (dx) / uTileSize, (dy) / uTileSize)
#define LOOK_PLAIN texture(uTiles, vec3(vFaceUv, vTile))
#else
uniform sampler2D uAtlas;
uniform vec2 uAtlasSize;
uniform vec2 uPixelSize; // 1 / uAtlasSize
in vec2 vUv;
#define TEXELS (vUv * uAtlasSize)
#define LOOK_TEXEL(at, lod) textureLod(uAtlas, (at) * uPixelSize, lod)
#define LOOK_GRAD(at, dx, dy) textureGrad(uAtlas, (at) * uPixelSize, (dx) * uPixelSize, (dy) * uPixelSize)
#define LOOK_PLAIN texture(uAtlas, vUv)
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

// The texel under `at`, with its edges one pixel soft. inverseSize: 1 / texels per pixel, each way.
vec2 sharp(vec2 at, vec2 inverseSize) {
    vec2 center = floor(at + 0.5);
    return center - 0.5 + clamp((at - center) * inverseSize + 0.5, 0.0, 1.0);
}

float level(float squared) {
    return max(0.0, 0.5 * log2(max(squared, 1e-10)));
}

vec4 sampleSharp(vec2 at, vec2 dx, vec2 dy) {
    vec2 texel = dx * dx + dy * dy;
    vec2 edge = sharp(at, inversesqrt(max(texel, vec2(1e-10))));
#ifdef SAMPLE_LOD
    return LOOK_TEXEL(edge, level(max(dot(dx, dx), dot(dy, dy))));
#else
    return LOOK_GRAD(edge, dx, dy);
#endif
}

// Looks like Minecraft's RGSS, which blends a sharp lookup for near texels with four for far ones, but blends the
// places to look at instead: one lookup for each pixel.
vec4 sampleRgss(vec2 at, vec2 dx, vec2 dy) {
    vec2 texel = dx * dx + dy * dy;
    float size = max(texel.x, texel.y); // texels per pixel, squared
    vec2 near = sharp(at, inversesqrt(max(texel, vec2(1e-10))));
    if (size <= 1.0) {
        return LOOK_TEXEL(near, 0.0);
    }
    float far = smoothstep(1.0, 2.0, sqrt(size));
    return LOOK_TEXEL(mix(near, at, far), 0.25 * log2(max(dot(dx, dx) * dot(dy, dy), 1.0)));
}

void main() {
#ifdef ATTR_TWO_SIDED
    if (!gl_FrontFacing && vTwoSided == 0) {
        discard;
    }
#endif
#ifdef FAST_SAMPLING
    // Hardware filtering (nearest texels, blended mip levels): one plain lookup.
#ifdef SAMPLE_LOD
    vec2 at = TEXELS;
    vec2 dx = dFdx(at);
    vec2 dy = dFdy(at);
    vec4 color = LOOK_TEXEL(at, level(max(dot(dx, dx), dot(dy, dy)))) * vColor;
#else
    vec4 color = LOOK_PLAIN * vColor;
#endif
#else
    vec2 at = TEXELS;
#ifdef RGSS
    vec4 color = sampleRgss(at, dFdx(at), dFdy(at)) * vColor;
#else
    vec4 color = sampleSharp(at, dFdx(at), dFdy(at)) * vColor;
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

pub const ATTR_GRID_VSH: &str = r#"// Tier C block faces as plain vertices, 16 bytes each (see mirror.rs).
layout(location = 0) in uvec4 aVertex;

out vec2 vFaceUv;
flat out float vTile;
out vec4 vColor;
out float vFog;

void main() {
    uint p = aVertex.x;
    vec3 local = vec3(float(p & 31u), float((p >> 5) & 31u), float((p >> 10) & 31u));
    vec3 pos = sectionOffset(aVertex.z) - uCameraFrac + local;
    gl_Position = uView * vec4(pos, 1.0); // uView: projection x view, combined on the CPU
    uint light = p >> 15;
    vColor = vec4(unpackArgb(aVertex.y).rgb, 1.0) * sampleLightmap(ivec2(int(light & 255u), int((light >> 8) & 255u)));
    vFaceUv = vec2(float(int(aVertex.y << 2) >> 26), float(int(aVertex.z << 4) >> 26));
    vTile = float(aVertex.w & 0xFFFu);
    // The fade start, in 16 ms, as far as 24 bits hold it.
    int start = int((aVertex.z >> 28) | ((aVertex.w >> 12) << 4));
    vFog = fogKeep(pos, uTime - ((((uTime >> 4) - start) & 0xFFFFFF) << 4));
}
"#;
