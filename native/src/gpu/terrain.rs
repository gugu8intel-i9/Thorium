//! Terrain draws. Tier B: quads pulled from buffer textures, one indirect multi-draw per segment.
//! Tier C (macOS / OpenGL 3.3): plain vertex arrays, glMultiDrawElementsBaseVertex per segment.
//! Tier A (GPU culling) isn't in this build; Java falls back to tier B.

use super::gl::*;
use super::{ms_since, Gpu, SavedState};
use crate::shaders;
use std::collections::HashMap;
use std::ffi::c_void;
use std::time::Instant;

const SHARED_QUADS: usize = 65536;
const FOG_BINDING: u32 = 10;
const PROJECTION_BINDING: u32 = 11;
const UNITS: usize = 6; // and one more when water has to stay out of boats

// Indices into the ints block (TerrainPipeline.java).
const I_TRANSLUCENT: usize = 0;
const I_TIER: usize = 1;
const I_COLOR: usize = 3;
const I_DEPTH: usize = 4;
const I_WIDTH: usize = 5;
const I_HEIGHT: usize = 6;
const I_FOG: usize = 7;
const I_PROJECTION: usize = 10;
const I_ATLAS: usize = 13;
const I_ATLAS_W: usize = 14;
const I_ATLAS_H: usize = 15;
const I_LIGHTMAP: usize = 16;
const I_MATERIALS: usize = 17;
const I_FAST: usize = 18;
const I_RGSS: usize = 19;
const I_ANISOTROPY: usize = 20;
const I_SAMPLE_MODE: usize = 21;
const I_INDEX_BUFFER: usize = 23;
const I_CAMERA_BLOCK: usize = 27;
const I_TIME: usize = 30;
const I_QUAD_TEX: usize = 31;
const I_PAGE_TEX: usize = 36;
const I_RANGE_START: usize = 41;
const I_RANGE_COUNT: usize = 46;
const I_SEGMENT_FIRST: usize = 51;
const I_SEGMENT_COUNT: usize = 56;
const I_UNIT_FACES: usize = 62;
const I_ATTRIBUTES: usize = 63;
const I_VERTEX_BUFFER: usize = 64;
const I_PIECE_QUADS: usize = 69;
const I_SKY: usize = 70;
const I_WATER_MASK: usize = 71;

#[derive(Clone, Copy, PartialEq, Eq, Hash)]
struct Key {
    stage: u8, // 0 grid, 1 free, 2 plain vertices, 3 plain block-face vertices
    cutout: u8, // 0 none, 1 = 0.5, 2 = 0.1
    two_sided: bool,
    unit_faces: bool,
    fast: bool,
    sample_lod: bool,
    sky_fog: bool,
    water_mask: bool,
    rgss: bool,
}

struct Program {
    id: GLuint,
    view: GLint,
    cam_block: GLint,
    cam_frac: GLint,
    time: GLint,
    fade: GLint,
    atlas_size: GLint,
    pixel_size: GLint,
    sample_mode: GLint,
}

pub struct Terrain {
    programs: HashMap<Key, Option<Program>>,
    vao_pull: GLuint,
    vao_attr: GLuint,
    shared_indices: GLuint,
    commands: GLuint,
    command_bytes: isize,
    sampler_fast: GLuint,
    sampler_smooth: GLuint,
    sampler_lightmap: GLuint,
    sampler_nearest_mip: GLuint,
    anisotropy: i32,
    fbo: GLuint,
    fbo_color: GLuint,
    fbo_depth: GLuint,
    pub reused_fbo: bool,
    streams: [GLuint; 4],
    stream_indices: Vec<u32>,
    /// What each stream buffer was last filled from: the visible draws, and the number of indices.
    stream_key: [Vec<i32>; 4],
    stream_len: [usize; 4],
    key: Vec<i32>,
    flush_quads: usize,
    counts: Vec<i32>,
    offsets: Vec<*const c_void>,
    bases: Vec<i32>,
}

pub unsafe fn create(g: &mut Gpu) -> i32 {
    if g.terrain.is_some() {
        return 0;
    }
    let gl = &g.gl;
    let mut vaos = [0u32; 2];
    (gl.glGenVertexArrays)(2, vaos.as_mut_ptr());
    let mut buffers = [0u32; 2];
    (gl.glGenBuffers)(2, buffers.as_mut_ptr());
    let mut indices = Vec::with_capacity(SHARED_QUADS * 6);
    for q in 0..SHARED_QUADS as u32 {
        let v = q * 4;
        indices.extend_from_slice(&[v, v + 1, v + 2, v, v + 2, v + 3]);
    }
    (gl.glBindBuffer)(COPY_WRITE_BUFFER, buffers[0]);
    (gl.glBufferData)(COPY_WRITE_BUFFER, (indices.len() * 4) as isize, indices.as_ptr() as *const c_void, STATIC_DRAW);
    (gl.glBindBuffer)(COPY_WRITE_BUFFER, 0);
    let mut samplers = [0u32; 4];
    (gl.glGenSamplers)(4, samplers.as_mut_ptr());
    let filters = [(NEAREST_MIPMAP_LINEAR, NEAREST), (LINEAR_MIPMAP_LINEAR, LINEAR), (LINEAR, LINEAR), (NEAREST_MIPMAP_NEAREST, NEAREST)];
    for (s, (min, mag)) in samplers.iter().zip(filters) {
        (gl.glSamplerParameteri)(*s, TEXTURE_MIN_FILTER, min);
        (gl.glSamplerParameteri)(*s, TEXTURE_MAG_FILTER, mag);
        (gl.glSamplerParameteri)(*s, TEXTURE_WRAP_S, CLAMP_TO_EDGE);
        (gl.glSamplerParameteri)(*s, TEXTURE_WRAP_T, CLAMP_TO_EDGE);
    }
    let mut fbo = 0;
    (gl.glGenFramebuffers)(1, &mut fbo);
    let mut streams = [0u32; 4];
    (gl.glGenBuffers)(4, streams.as_mut_ptr());
    g.terrain = Some(Terrain {
        programs: HashMap::new(),
        vao_pull: vaos[0],
        vao_attr: vaos[1],
        shared_indices: buffers[0],
        commands: buffers[1],
        command_bytes: 0,
        sampler_fast: samplers[0],
        sampler_smooth: samplers[1],
        sampler_lightmap: samplers[2],
        sampler_nearest_mip: samplers[3],
        anisotropy: 1,
        fbo,
        fbo_color: 0,
        fbo_depth: 0,
        reused_fbo: false,
        streams,
        stream_indices: Vec::new(),
        stream_key: Default::default(),
        stream_len: [0; 4],
        key: Vec::new(),
        flush_quads: std::env::var("THORIUM_FLUSH_QUADS").ok().and_then(|v| v.parse().ok()).unwrap_or(0),
        counts: Vec::new(),
        offsets: Vec::new(),
        bases: Vec::new(),
    });
    // Build the common programs now so a broken driver shows up at start, not mid-frame.
    for stage in [0u8, 1, 2, 3] {
        if program(g, Key { stage, cutout: 0, two_sided: false, unit_faces: false, fast: true, sample_lod: false, sky_fog: false, water_mask: false, rgss: false }).is_none() {
            return -1;
        }
    }
    // The plain-vertex programs a frame really uses, too: compiling one on first sight makes a visible pause.
    // Smooth textures (Minecraft's "Fancy" setting) or plain ones, whichever the player has.
    for sky_fog in [false, true] {
        for fast in [false, true] {
            let list = [(3u8, 0u8, false, false), (3, 1, false, false), (2, 0, false, false), (2, 1, false, false), (2, 2, true, false), (2, 2, true, true)];
            for (stage, cutout, two_sided, water_mask) in list {
                program(g, Key { stage, cutout, two_sided, unit_faces: false, fast, sample_lod: false, sky_fog, water_mask, rgss: !fast });
            }
        }
    }
    0
}

pub unsafe fn destroy(g: &mut Gpu) {
    let Some(t) = g.terrain.take() else { return };
    let gl = &g.gl;
    for p in t.programs.values().flatten() {
        (gl.glDeleteProgram)(p.id);
    }
    let vaos = [t.vao_pull, t.vao_attr];
    (gl.glDeleteVertexArrays)(2, vaos.as_ptr());
    let buffers = [t.shared_indices, t.commands];
    (gl.glDeleteBuffers)(2, buffers.as_ptr());
    (gl.glDeleteBuffers)(4, t.streams.as_ptr());
    let samplers = [t.sampler_fast, t.sampler_smooth, t.sampler_lightmap, t.sampler_nearest_mip];
    (gl.glDeleteSamplers)(4, samplers.as_ptr());
    (gl.glDeleteFramebuffers)(1, &t.fbo);
}

unsafe fn program(g: &mut Gpu, key: Key) -> Option<&Program> {
    let exists = g.terrain.as_ref()?.programs.contains_key(&key);
    if !exists {
        let mut defines = String::new();
        if key.stage == 0 || key.stage == 3 {
            defines.push_str("#define GRID\n");
        }
        if key.unit_faces && (key.stage == 0 || key.stage == 3) {
            defines.push_str("#define UNIT_FACES\n");
        }
        match key.cutout {
            1 => defines.push_str("#define ALPHA_CUTOUT 0.5\n"),
            2 => defines.push_str("#define ALPHA_CUTOUT 0.1\n"),
            _ => {}
        }
        if key.two_sided {
            defines.push_str("#define ATTR_TWO_SIDED\n");
        }
        if key.fast {
            defines.push_str("#define FAST_SAMPLING\n");
        }
        if key.sample_lod {
            defines.push_str("#define SAMPLE_LOD\n");
        }
        if key.sky_fog {
            defines.push_str("#define SKY_FOG\n");
        }
        if key.rgss {
            defines.push_str("#define RGSS\n");
        }
        if key.water_mask {
            defines.push_str("#define WATER_MASK\n");
        }
        let body = match key.stage {
            0 => shaders::GRID_VSH,
            1 => shaders::FREE_VSH,
            2 => shaders::ATTR_VSH,
            _ => shaders::ATTR_GRID_VSH,
        };
        let vs = format!(
            "#version 330 core\n{defines}#define THORIUM_VERTEX\n{}{}{}",
            shaders::COMMON,
            shaders::VERTEX_COMMON,
            body
        );
        let mut fs = format!("#version 330 core\n{defines}{}{}", shaders::COMMON, shaders::TERRAIN_FSH);
        if std::env::var("THORIUM_DEBUG_FS").is_ok() {
            // Experiment: colour only, no texture, fog or cut-out.
            let inputs = if (key.stage == 0 || key.stage == 3) && !key.unit_faces { "in vec2 vFaceUv; flat in vec4 vSprite;" } else { "in vec2 vUv;" };
            fs = format!("#version 330 core\n{inputs} in vec4 vColor; in float vFog;{} out vec4 fragColor; void main() {{ fragColor = vColor; }}", if key.two_sided { " flat in int vTwoSided;" } else { "" });
        }
        let name = ["grid", "free", "plain", "plain faces"][key.stage as usize];
        let built = match g.compile(name, &vs, &fs) {
            None => None,
            Some(id) => {
                let gl = &g.gl;
                (gl.glUseProgram)(id);
                for (n, unit) in [("uAtlas", 0), ("uLightmap", 1), ("uQuads", 2), ("uPageTable", 3), ("uMaterials", 4), ("uSky", 5), ("uWaterMask", 6)] {
                    let loc = g.uniform(id, n);
                    if loc >= 0 {
                        (gl.glUniform1i)(loc, unit);
                    }
                }
                for (n, binding) in [("Fog\0", FOG_BINDING), ("Projection\0", PROJECTION_BINDING)] {
                    let index = (gl.glGetUniformBlockIndex)(id, n.as_ptr());
                    if index != u32::MAX {
                        (gl.glUniformBlockBinding)(id, index, binding);
                    }
                }
                Some(Program {
                    id,
                    view: g.uniform(id, "uView"),
                    cam_block: g.uniform(id, "uCameraBlock"),
                    cam_frac: g.uniform(id, "uCameraFrac"),
                    time: g.uniform(id, "uTime"),
                    fade: g.uniform(id, "uFadeDuration"),
                    atlas_size: g.uniform(id, "uAtlasSize"),
                    pixel_size: g.uniform(id, "uPixelSize"),
                    sample_mode: g.uniform(id, "uSampleMode"),
                })
            }
        };
        g.terrain.as_mut()?.programs.insert(key, built);
    }
    g.terrain.as_ref()?.programs.get(&key)?.as_ref()
}

pub unsafe fn upload_commands(g: &mut Gpu, data: *const i32, ints: i32) {
    let t0 = Instant::now();
    let Some(t) = g.terrain.as_mut() else { return };
    let gl = &g.gl;
    let bytes = ints as isize * 4;
    (gl.glBindBuffer)(COPY_WRITE_BUFFER, t.commands);
    if bytes > t.command_bytes {
        t.command_bytes = (bytes * 3 / 2).max(1 << 16);
        (gl.glBufferData)(COPY_WRITE_BUFFER, t.command_bytes, std::ptr::null(), STREAM_DRAW);
    }
    if bytes > 0 {
        (gl.glBufferSubData)(COPY_WRITE_BUFFER, 0, bytes, data as *const c_void);
    }
    (gl.glBindBuffer)(COPY_WRITE_BUFFER, 0);
    g.timings[1] += ms_since(t0);
}

/// Draws one pass (opaque kinds 0-3, or translucent kind 4). Returns 0, or -1 with the error set.
pub unsafe fn render(g: &mut Gpu, p: &[i32], f: &[f32], commands: *const i32, command_ints: i32, segments: &[i32]) -> i32 {
    let t0 = Instant::now();
    if g.terrain.is_none() {
        g.error = "terrain not created".into();
        return -1;
    }
    let translucent = p[I_TRANSLUCENT] != 0;
    let tier_c = p[I_TIER] == 2 || p[I_ATTRIBUTES] != 0;
    if !tier_c && !g.has_indirect {
        g.error = "indirect draws unavailable".into();
        return -1;
    }
    let fast = p[I_FAST] != 0;
    let unit_faces = p[I_UNIT_FACES] != 0;
    let kinds: &[usize] = if translucent { &[4] } else { &[0, 1, 2, 3] };

    // Build any programs this pass needs before touching state.
    let keys: Vec<(usize, Key)> = kinds
        .iter()
        .map(|&kind| {
            let cutout = match kind {
                1 | 3 => 1,
                4 => 2,
                _ => 0,
            };
            let stage = match (tier_c, kind <= 1) {
                (true, true) => 3,
                (true, false) => 2,
                (false, true) => 0,
                (false, false) => 1,
            };
            (kind, Key { stage, cutout, two_sided: tier_c && kind == 4, unit_faces: unit_faces && (stage == 0 || stage == 3), fast, sample_lod: p[I_SAMPLE_MODE] == 1, sky_fog: p[I_SKY] > 0, water_mask: kind == 4 && p[I_WATER_MASK] > 0, rgss: !fast && p[I_RGSS] != 0 })
        })
        .collect();
    for &(_, k) in &keys {
        if program(g, k).is_none() {
            return -1;
        }
    }

    let units = UNITS + (p[I_WATER_MASK] > 0) as usize;
    let saved = SavedState::save(g, units, !tier_c);
    let gl = &g.gl;
    let t = g.terrain.as_mut().unwrap();

    // Target: Minecraft's colour and depth textures. When the framebuffer Minecraft has bound already holds them,
    // draw into it: switching framebuffers makes some drivers finish or split their queued work.
    let (color, depth) = (p[I_COLOR] as u32, p[I_DEPTH] as u32);
    let current = saved.draw_fbo() as u32;
    let mut reuse = false;
    if current != 0 && current != t.fbo {
        let mut c = 0;
        let mut d = 0;
        (gl.glGetFramebufferAttachmentParameteriv)(DRAW_FRAMEBUFFER, COLOR_ATTACHMENT0, FRAMEBUFFER_ATTACHMENT_OBJECT_NAME, &mut c);
        (gl.glGetFramebufferAttachmentParameteriv)(DRAW_FRAMEBUFFER, DEPTH_ATTACHMENT, FRAMEBUFFER_ATTACHMENT_OBJECT_NAME, &mut d);
        reuse = c as u32 == color && d as u32 == depth;
    }
    t.reused_fbo = reuse;
    if !reuse {
        (gl.glBindFramebuffer)(DRAW_FRAMEBUFFER, t.fbo);
    }
    if !reuse && (t.fbo_color != color || t.fbo_depth != depth) {
        (gl.glFramebufferTexture2D)(DRAW_FRAMEBUFFER, COLOR_ATTACHMENT0, TEXTURE_2D, color, 0);
        (gl.glFramebufferTexture2D)(DRAW_FRAMEBUFFER, DEPTH_ATTACHMENT, TEXTURE_2D, depth, 0);
        t.fbo_color = color;
        t.fbo_depth = depth;
    }
    (gl.glViewport)(0, 0, p[I_WIDTH], p[I_HEIGHT]);
    (gl.glEnable)(DEPTH_TEST);
    (gl.glDepthFunc)(GEQUAL); // Minecraft draws with reversed depth
    (gl.glDepthMask)(1);
    (gl.glColorMask)(1, 1, 1, 1);
    (gl.glDisable)(SCISSOR_TEST);
    (gl.glDisable)(POLYGON_OFFSET_FILL);
    if translucent {
        (gl.glEnable)(BLEND);
        (gl.glBlendFuncSeparate)(SRC_ALPHA, ONE_MINUS_SRC_ALPHA, ONE, ONE_MINUS_SRC_ALPHA);
    } else {
        (gl.glDisable)(BLEND);
    }
    (gl.glBindBufferRange)(UNIFORM_BUFFER, FOG_BINDING, p[I_FOG] as u32, p[I_FOG + 1] as isize, p[I_FOG + 2] as isize);
    (gl.glBindBufferRange)(
        UNIFORM_BUFFER,
        PROJECTION_BINDING,
        p[I_PROJECTION] as u32,
        p[I_PROJECTION + 1] as isize,
        p[I_PROJECTION + 2] as isize,
    );

    let anisotropy = p[I_ANISOTROPY].max(1);
    // I_FAST: 0 smooth filtering in the shader, 1 hardware nearest texels with blended mip levels, 2 nearest mip level.
    let atlas_sampler = match p[I_FAST] {
        0 => t.sampler_smooth,
        2 => t.sampler_nearest_mip,
        _ => t.sampler_fast,
    };
    if anisotropy != t.anisotropy {
        for s in [t.sampler_fast, t.sampler_smooth, t.sampler_nearest_mip] {
            (gl.glSamplerParameterf)(s, TEXTURE_MAX_ANISOTROPY, anisotropy as f32);
        }
        t.anisotropy = anisotropy;
    }
    (gl.glActiveTexture)(TEXTURE0);
    (gl.glBindTexture)(TEXTURE_2D, p[I_ATLAS] as u32);
    (gl.glBindSampler)(0, atlas_sampler);
    (gl.glActiveTexture)(TEXTURE0 + 1);
    (gl.glBindTexture)(TEXTURE_2D, p[I_LIGHTMAP] as u32);
    (gl.glBindSampler)(1, t.sampler_lightmap);
    for u in 2..UNITS as u32 {
        (gl.glBindSampler)(u, 0);
    }
    (gl.glActiveTexture)(TEXTURE0 + 4);
    (gl.glBindTexture)(TEXTURE_BUFFER, p[I_MATERIALS] as u32);
    if p[I_SKY] > 0 {
        (gl.glActiveTexture)(TEXTURE0 + 5);
        (gl.glBindTexture)(TEXTURE_2D, p[I_SKY] as u32);
        (gl.glBindSampler)(5, t.sampler_lightmap); // no mip levels: keeps the texture complete for texelFetch
    }
    if p[I_WATER_MASK] > 0 {
        (gl.glActiveTexture)(TEXTURE0 + 6);
        (gl.glBindTexture)(TEXTURE_2D, p[I_WATER_MASK] as u32);
        (gl.glBindSampler)(6, t.sampler_lightmap);
    }

    if tier_c {
        (gl.glBindVertexArray)(t.vao_attr);
    } else {
        (gl.glBindVertexArray)(t.vao_pull);
        (gl.glBindBuffer)(DRAW_INDIRECT_BUFFER, t.commands);
    }
    let state_ms = ms_since(t0);
    let mut draw_ms = 0.0;

    for &(kind, key) in &keys {
        let start = p[I_RANGE_START + kind];
        let count = p[I_RANGE_COUNT + kind];
        if count <= 0 {
            continue;
        }
        // Command ranges for this kind: its segments, or the whole range when it has none.
        let mut ranges: Vec<(i32, i32)> = Vec::new();
        let first_seg = p[I_SEGMENT_FIRST + kind];
        let seg_count = if kind < 4 { p[I_SEGMENT_COUNT + kind] } else { 0 };
        if seg_count > 0 {
            let mut from = start;
            for s in 0..seg_count {
                let idx = (first_seg + s) as usize;
                if idx >= segments.len() {
                    break;
                }
                let end = segments[idx];
                if end > from {
                    ranges.push((from, end));
                }
                from = end;
            }
        } else {
            ranges.push((start, start + count));
        }

        let prog = t_program(&g.terrain, key);
        (gl.glUseProgram)(prog.id);
        (gl.glUniformMatrix4fv)(prog.view, 1, 0, f.as_ptr());
        (gl.glUniform3i)(prog.cam_block, p[I_CAMERA_BLOCK], p[I_CAMERA_BLOCK + 1], p[I_CAMERA_BLOCK + 2]);
        (gl.glUniform3f)(prog.cam_frac, f[16], f[17], f[18]);
        (gl.glUniform1i)(prog.time, p[I_TIME]);
        (gl.glUniform1f)(prog.fade, f[19]);
        (gl.glUniform2f)(prog.atlas_size, p[I_ATLAS_W] as f32, p[I_ATLAS_H] as f32);
        (gl.glUniform2f)(prog.pixel_size, 1.0 / p[I_ATLAS_W] as f32, 1.0 / p[I_ATLAS_H] as f32);
        (gl.glUniform1i)(prog.sample_mode, p[I_SAMPLE_MODE]);

        let elements = if kind == 4 { p[I_INDEX_BUFFER] as u32 } else { g.terrain.as_ref().unwrap().shared_indices };
        (gl.glBindBuffer)(ELEMENT_ARRAY_BUFFER, elements);
        if tier_c {
            if kind == 4 {
                (gl.glDisable)(CULL_FACE); // two-sided: fluid surfaces are stored once
            } else {
                (gl.glEnable)(CULL_FACE);
            }
            let vbo = p[I_VERTEX_BUFFER + kind] as u32;
            if vbo == 0 {
                continue;
            }
            (gl.glBindBuffer)(ARRAY_BUFFER, vbo);
            (gl.glEnableVertexAttribArray)(0);
            (gl.glEnableVertexAttribArray)(1);
            // Block faces and free quads differ in what the second half holds; see mirror.rs.
            (gl.glVertexAttribIPointer)(0, 4, UNSIGNED_INT, 32, std::ptr::null());
            (gl.glVertexAttribIPointer)(1, 4, INT, 32, 16 as *const c_void);
        } else {
            (gl.glEnable)(CULL_FACE);
            (gl.glActiveTexture)(TEXTURE0 + 2);
            (gl.glBindTexture)(TEXTURE_BUFFER, p[I_QUAD_TEX + kind] as u32);
            (gl.glActiveTexture)(TEXTURE0 + 3);
            (gl.glBindTexture)(TEXTURE_BUFFER, p[I_PAGE_TEX + kind] as u32);
        }

        let td = Instant::now();
        if tier_c && kind < 4 {
            // One draw for the whole kind: the visible quads' indices, written here each frame. Apple's drivers
            // pay for every draw inside a multi-draw on the processor; this keeps it to one, wastes no quads on
            // gaps, and keeps the near-to-far order.
            let t = g.terrain.as_mut().unwrap();
            t.key.clear();
            let mut quads_total = 0usize;
            for (from, to) in ranges {
                let (from, to) = (from.max(0), to.min(command_ints / 5));
                for c in from..to.max(from) {
                    let cmd = commands.add(c as usize * 5);
                    let quads = (*cmd).max(0) / 6;
                    if quads > 0 {
                        t.key.extend_from_slice(&[quads, (*cmd.add(3)).max(0)]);
                        quads_total += quads as usize;
                    }
                }
            }
            let n = quads_total * 6;
            // The same draws as last frame (standing still, or turning within what is loaded): the list is still there.
            let fresh = t.stream_len[kind] != n || t.stream_key[kind] != t.key;
            if n > 0 {
                (gl.glBindBuffer)(ELEMENT_ARRAY_BUFFER, t.streams[kind]);
                if fresh {
                    fill_indices(&mut t.stream_indices, &t.key, quads_total);
                    (gl.glBufferData)(ELEMENT_ARRAY_BUFFER, (n * 4) as isize, t.stream_indices.as_ptr() as *const c_void, STREAM_DRAW);
                    std::mem::swap(&mut t.stream_key[kind], &mut t.key);
                    t.stream_len[kind] = n;
                }
                // Pieces, each handed to the driver at once: a renderer that works on the processor can draw one
                // piece while this thread prepares the next (one big draw keeps it idle until the end).
                let piece = if t.flush_quads > 0 { t.flush_quads } else { p[I_PIECE_QUADS].max(0) as usize } * 6;
                if piece > 0 {
                    let mut at = 0usize;
                    while at < n {
                        let count = piece.min(n - at);
                        (gl.glDrawElements)(TRIANGLES, count as i32, UNSIGNED_INT, (at * 4) as *const c_void);
                        (gl.glFlush)();
                        at += count;
                    }
                } else {
                    (gl.glDrawElements)(TRIANGLES, n as i32, UNSIGNED_INT, std::ptr::null());
                }
            }
            draw_ms += ms_since(td);
            continue;
        }
        for (from, to) in ranges {
            let (from, to) = (from.max(0), to.min(command_ints / 5));
            if to <= from {
                continue;
            }
            if tier_c {
                let t = g.terrain.as_mut().unwrap();
                t.counts.clear();
                t.offsets.clear();
                t.bases.clear();
                for c in from..to {
                    let cmd = commands.add(c as usize * 5);
                    let n = *cmd;
                    if n <= 0 {
                        continue;
                    }
                    t.counts.push(n);
                    t.offsets.push((*cmd.add(2) as usize * 4) as *const c_void);
                    t.bases.push(*cmd.add(3));
                }
                if !t.counts.is_empty() {
                    (gl.glMultiDrawElementsBaseVertex)(
                        TRIANGLES,
                        t.counts.as_ptr(),
                        UNSIGNED_INT,
                        t.offsets.as_ptr(),
                        t.counts.len() as i32,
                        t.bases.as_ptr(),
                    );
                }
            } else {
                (gl.glMultiDrawElementsIndirect)(TRIANGLES, UNSIGNED_INT, (from as usize * 20) as *const c_void, to - from, 20);
            }
        }
        draw_ms += ms_since(td);
    }

    let tr = Instant::now();
    saved.restore(g, units, !tier_c);
    g.timings[0] += state_ms + ms_since(tr);
    g.timings[2] += draw_ms;
    0
}

/// Two triangles for every quad of each (quad count, first vertex) pair.
fn fill_indices(out: &mut Vec<u32>, runs: &[i32], quads: usize) {
    const CORNERS: [u32; 6] = [0, 1, 2, 0, 2, 3];
    out.resize(quads * 6, 0);
    let mut rest = out.as_mut_slice();
    for run in runs.chunks_exact(2) {
        let (now, later) = rest.split_at_mut(run[0] as usize * 6);
        for (q, six) in now.chunks_exact_mut(6).enumerate() {
            let v = run[1] as u32 + q as u32 * 4;
            for (i, c) in six.iter_mut().zip(CORNERS) {
                *i = v + c;
            }
        }
        rest = later;
    }
}

fn t_program(t: &Option<Terrain>, key: Key) -> &Program {
    t.as_ref().unwrap().programs.get(&key).unwrap().as_ref().unwrap()
}
