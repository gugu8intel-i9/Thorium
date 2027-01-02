//! Terrain draws. Tier B: quads pulled from buffer textures, one indirect multi-draw per segment.
//! Tier C (macOS / OpenGL 3.3): plain vertex arrays, glMultiDrawElementsBaseVertex per segment.

use super::gl::*;
use super::kept::Target;
use super::tiles::Atlas;
use super::{ms_since, Gpu, SavedState};
use crate::shaders;
use std::collections::HashMap;
use std::ffi::c_void;
use std::time::Instant;

const SHARED_QUADS: usize = 65536;
const FOG_BINDING: u32 = 10;
const PROJECTION_BINDING: u32 = 11;
const UNITS: usize = 6; // and one more when water has to stay out of boats

/// A stretch of one of Minecraft's own buffers.
#[derive(Clone, Copy, Default)]
pub struct Stretch {
    pub buffer: u32,
    pub from: isize,
    pub bytes: isize,
}

/// How the textures are read.
#[derive(Clone, Copy, Default)]
pub struct Sampling {
    /// 0 smooth filtering in the shader, 1 nearest texels with blended sizes, 2 the nearest size.
    pub fast: i32,
    pub smooth: bool,
    pub anisotropy: i32,
    pub simple_mip: bool,
}

/// Where one kind of face is, and which of it to draw.
#[derive(Clone, Copy, Default)]
pub struct KindDraws {
    /// Plain vertices, or the textures with the faces and with whose the pages are.
    pub buffers: [u32; 3],
    /// First command and how many.
    pub span: (i32, i32),
    /// First segment and how many.
    pub segments: (i32, i32),
}

/// Everything about one pass of the land, solid or see-through.
#[derive(Default)]
pub struct Pass {
    pub translucent: bool,
    /// Plain vertices for old cards.
    pub plain: bool,
    pub target: Target,
    pub fog: Stretch,
    pub projection: Stretch,
    pub atlas: Atlas,
    pub lightmap: u32,
    pub materials: u32,
    pub sampling: Sampling,
    pub index_buffer: u32,
    pub tiles: (u32, i32),
    /// Hand the driver this many faces at a time, or 0 for all at once.
    pub piece_quads: usize,
    /// The sky the land fades into, or 0 for plain fog.
    pub sky: u32,
    /// The depths water must stay behind (inside boats), or 0 without any.
    pub water_mask: u32,
    pub view: [f32; 16],
    pub camera_block: [i32; 3],
    pub camera_fraction: [f32; 3],
    pub time: i32,
    pub fade_ms: f32,
    pub kinds: [KindDraws; 5],
}

#[derive(Clone, Copy, PartialEq, Eq, Hash)]
struct Key {
    stage: u8, // 0 grid, 1 free, 2 plain vertices, 3 plain block-face vertices
    cutout: u8, // 0 none, 1 = 0.5, 2 = 0.1
    two_sided: bool,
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
    tile_size: GLint,
}

pub struct Terrain {
    programs: HashMap<Key, Option<Program>>,
    vao_pull: GLuint,
    vao_attr: GLuint,
    shared_indices: GLuint,
    commands: GLuint,
    command_bytes: isize,
    /// For the atlas, by Sampling::fast, and the same again for the tiles, which repeat.
    atlas_samplers: [GLuint; 6],
    sampler_lightmap: GLuint,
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
    let mut samplers = [0u32; 7];
    (gl.glGenSamplers)(7, samplers.as_mut_ptr());
    let filters = [(LINEAR_MIPMAP_LINEAR, LINEAR), (NEAREST_MIPMAP_LINEAR, NEAREST), (NEAREST_MIPMAP_NEAREST, NEAREST)];
    for (i, s) in samplers.iter().enumerate() {
        let (min, mag) = if i < 6 { filters[i % 3] } else { (LINEAR, LINEAR) };
        let wrap = if (3..6).contains(&i) { REPEAT } else { CLAMP_TO_EDGE };
        (gl.glSamplerParameteri)(*s, TEXTURE_MIN_FILTER, min);
        (gl.glSamplerParameteri)(*s, TEXTURE_MAG_FILTER, mag);
        (gl.glSamplerParameteri)(*s, TEXTURE_WRAP_S, wrap);
        (gl.glSamplerParameteri)(*s, TEXTURE_WRAP_T, wrap);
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
        atlas_samplers: std::array::from_fn(|i| samplers[i]),
        sampler_lightmap: samplers[6],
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
        if program(g, Key { stage, cutout: 0, two_sided: false, fast: true, sample_lod: false, sky_fog: false, water_mask: false, rgss: false }).is_none() {
            return -1;
        }
    }
    // The plain-vertex programs a frame really uses, too: compiling one on first sight makes a visible pause.
    // Smooth textures (Minecraft's "Fancy" setting) or plain ones, whichever the player has.
    for sky_fog in [false, true] {
        for fast in [false, true] {
            let list = [(3u8, 0u8, false, false), (3, 1, false, false), (2, 0, false, false), (2, 1, false, false), (2, 2, true, false), (2, 2, true, true)];
            for (stage, cutout, two_sided, water_mask) in list {
                program(g, Key { stage, cutout, two_sided, fast, sample_lod: false, sky_fog, water_mask, rgss: !fast });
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
    (gl.glDeleteSamplers)(6, t.atlas_samplers.as_ptr());
    (gl.glDeleteSamplers)(1, &t.sampler_lightmap);
    (gl.glDeleteFramebuffers)(1, &t.fbo);
}

unsafe fn program(g: &mut Gpu, key: Key) -> Option<&Program> {
    let exists = g.terrain.as_ref()?.programs.contains_key(&key);
    if !exists {
        let mut defines = String::new();
        if key.stage == 0 || key.stage == 3 {
            defines.push_str("#define GRID\n");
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
        let extra = if key.stage >= 2 { shaders::ATTR_COMMON } else { "" };
        let vs = format!(
            "#version 330 core\n{defines}#define THORIUM_VERTEX\n{}{}{extra}{body}",
            shaders::COMMON,
            shaders::VERTEX_COMMON,
        );
        let fs = format!("#version 330 core\n{defines}{}{}", shaders::COMMON, shaders::TERRAIN_FSH);
        let name = ["grid", "free", "plain", "plain faces"][key.stage as usize];
        let built = match g.compile(name, &vs, &fs) {
            None => None,
            Some(id) => {
                let gl = &g.gl;
                (gl.glUseProgram)(id);
                for (n, unit) in [("uAtlas", 0), ("uTiles", 0), ("uLightmap", 1), ("uQuads", 2), ("uPageTable", 3), ("uMaterials", 4), ("uSky", 5), ("uWaterMask", 6)] {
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
                    tile_size: g.uniform(id, "uTileSize"),
                })
            }
        };
        g.terrain.as_mut()?.programs.insert(key, built);
    }
    g.terrain.as_ref()?.programs.get(&key)?.as_ref()
}

pub unsafe fn upload_commands(g: &mut Gpu, commands: &[i32]) {
    let t0 = Instant::now();
    let Some(t) = g.terrain.as_mut() else { return };
    let gl = &g.gl;
    let bytes = std::mem::size_of_val(commands) as isize;
    (gl.glBindBuffer)(COPY_WRITE_BUFFER, t.commands);
    if bytes > t.command_bytes {
        t.command_bytes = (bytes * 3 / 2).max(1 << 16);
        (gl.glBufferData)(COPY_WRITE_BUFFER, t.command_bytes, std::ptr::null(), STREAM_DRAW);
    }
    if bytes > 0 {
        (gl.glBufferSubData)(COPY_WRITE_BUFFER, 0, bytes, commands.as_ptr() as *const c_void);
    }
    (gl.glBindBuffer)(COPY_WRITE_BUFFER, 0);
    g.timings[1] += ms_since(t0);
}

/// Draws one pass (opaque kinds 0-3, or translucent kind 4). Returns 0, or -1 with the error set.
pub unsafe fn render(g: &mut Gpu, p: &Pass, commands: &[i32], segments: &[i32]) -> i32 {
    let command_ints = commands.len() as i32;
    let commands = commands.as_ptr();
    let t0 = Instant::now();
    if g.terrain.is_none() {
        g.error = "terrain not created".into();
        return -1;
    }
    let translucent = p.translucent;
    let tier_c = p.plain;
    if !tier_c && !g.has_indirect {
        g.error = "indirect draws unavailable".into();
        return -1;
    }
    let fast = p.sampling.fast != 0;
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
            (kind, Key { stage, cutout, two_sided: tier_c && kind == 4, fast, sample_lod: p.sampling.simple_mip, sky_fog: p.sky > 0, water_mask: kind == 4 && p.water_mask > 0, rgss: !fast && p.sampling.smooth })
        })
        .collect();
    for &(_, k) in &keys {
        if program(g, k).is_none() {
            return -1;
        }
    }

    let units = UNITS + (p.water_mask > 0) as usize;
    let saved = SavedState::save(g, units, !tier_c);
    let gl = &g.gl;
    let t = g.terrain.as_mut().unwrap();

    // Target: Minecraft's colour and depth textures. When the framebuffer Minecraft has bound already holds them,
    // draw into it: switching framebuffers makes some drivers finish or split their queued work.
    let (color, depth) = (p.target.color, p.target.depth);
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
    (gl.glViewport)(0, 0, p.target.width, p.target.height);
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
    (gl.glBindBufferRange)(UNIFORM_BUFFER, FOG_BINDING, p.fog.buffer, p.fog.from, p.fog.bytes);
    (gl.glBindBufferRange)(
        UNIFORM_BUFFER,
        PROJECTION_BINDING,
        p.projection.buffer,
        p.projection.from,
        p.projection.bytes,
    );

    let anisotropy = p.sampling.anisotropy.max(1);
    let filter = p.sampling.fast.clamp(0, 2) as usize;
    if anisotropy != t.anisotropy {
        for s in t.atlas_samplers {
            (gl.glSamplerParameterf)(s, TEXTURE_MAX_ANISOTROPY, anisotropy as f32);
        }
        t.anisotropy = anisotropy;
    }
    (gl.glActiveTexture)(TEXTURE0);
    (gl.glBindTexture)(TEXTURE_2D, p.atlas.texture);
    let atlas_samplers = [t.atlas_samplers[filter], t.atlas_samplers[filter + 3]];
    (gl.glBindTexture)(TEXTURE_2D_ARRAY, p.tiles.0);
    (gl.glActiveTexture)(TEXTURE0 + 1);
    (gl.glBindTexture)(TEXTURE_2D, p.lightmap);
    (gl.glBindSampler)(1, t.sampler_lightmap);
    for u in 2..UNITS as u32 {
        (gl.glBindSampler)(u, 0);
    }
    (gl.glActiveTexture)(TEXTURE0 + 4);
    (gl.glBindTexture)(TEXTURE_BUFFER, p.materials);
    if p.sky > 0 {
        (gl.glActiveTexture)(TEXTURE0 + 5);
        (gl.glBindTexture)(TEXTURE_2D, p.sky);
        (gl.glBindSampler)(5, t.sampler_lightmap); // no mip levels: keeps the texture complete for texelFetch
    }
    if p.water_mask > 0 {
        (gl.glActiveTexture)(TEXTURE0 + 6);
        (gl.glBindTexture)(TEXTURE_2D, p.water_mask);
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
        let draws = &p.kinds[kind];
        let (start, count) = draws.span;
        if count <= 0 {
            continue;
        }
        // Command ranges for this kind: its segments, or the whole range when it has none.
        let mut ranges: Vec<(i32, i32)> = Vec::new();
        let (first_seg, seg_count) = draws.segments;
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
        (gl.glUniformMatrix4fv)(prog.view, 1, 0, p.view.as_ptr());
        (gl.glUniform3i)(prog.cam_block, p.camera_block[0], p.camera_block[1], p.camera_block[2]);
        (gl.glUniform3f)(prog.cam_frac, p.camera_fraction[0], p.camera_fraction[1], p.camera_fraction[2]);
        (gl.glUniform1i)(prog.time, p.time);
        (gl.glUniform1f)(prog.fade, p.fade_ms);
        (gl.glUniform2f)(prog.atlas_size, p.atlas.width as f32, p.atlas.height as f32);
        (gl.glUniform2f)(prog.pixel_size, 1.0 / p.atlas.width as f32, 1.0 / p.atlas.height as f32);
        (gl.glUniform1f)(prog.tile_size, p.tiles.1 as f32);

        (gl.glBindSampler)(0, atlas_samplers[(kind <= 1) as usize]);
        let elements = if kind == 4 { p.index_buffer } else { g.terrain.as_ref().unwrap().shared_indices };
        (gl.glBindBuffer)(ELEMENT_ARRAY_BUFFER, elements);
        if tier_c {
            if kind == 4 {
                (gl.glDisable)(CULL_FACE); // two-sided: fluid surfaces are stored once
            } else {
                (gl.glEnable)(CULL_FACE);
            }
            let vbo = draws.buffers[0];
            if vbo == 0 {
                continue;
            }
            (gl.glBindBuffer)(ARRAY_BUFFER, vbo);
            (gl.glEnableVertexAttribArray)(0);
            if kind <= 1 {
                (gl.glDisableVertexAttribArray)(1);
                (gl.glVertexAttribIPointer)(0, 4, UNSIGNED_INT, 16, std::ptr::null());
            } else {
                (gl.glEnableVertexAttribArray)(1);
                (gl.glVertexAttribIPointer)(0, 4, UNSIGNED_INT, 24, std::ptr::null());
                (gl.glVertexAttribIPointer)(1, 2, UNSIGNED_INT, 24, 16 as *const c_void);
            }
        } else {
            (gl.glEnable)(CULL_FACE);
            (gl.glActiveTexture)(TEXTURE0 + 2);
            (gl.glBindTexture)(TEXTURE_BUFFER, draws.buffers[1]);
            (gl.glActiveTexture)(TEXTURE0 + 3);
            (gl.glBindTexture)(TEXTURE_BUFFER, draws.buffers[2]);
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
                let piece = if t.flush_quads > 0 { t.flush_quads } else { p.piece_quads } * 6;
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
    (g.gl.glActiveTexture)(TEXTURE0);
    (g.gl.glBindTexture)(TEXTURE_2D_ARRAY, 0);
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
