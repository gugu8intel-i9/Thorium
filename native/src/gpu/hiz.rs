//! Depth copy for hiding things behind terrain: the depth buffer shrunk on the GPU (keeping the farthest
//! value of each tile), then read back without ever waiting.
//!
//! capture() only draws the small copy (into the slot's own texture). The read into a pixel buffer is issued at the
//! start of the next frame, when that copy is long finished: issued straight away, the read makes some drivers
//! (software ones especially) finish every queued draw first, which leaves the rest of the frame waiting.

use super::gl::*;
use super::{ms_since, Gpu, SavedState};
use crate::shaders;
use std::time::Instant;

pub const SLOTS: usize = 3;
const TARGET_WIDTH: i32 = 480;

#[derive(Default, Clone, Copy, PartialEq)]
enum State {
    #[default]
    Free,
    /// The small copy is drawn; its read-back isn't issued yet.
    Drawn,
    /// Read into the pixel buffer, waiting for the fence.
    Reading,
}

#[derive(Default)]
struct Slot {
    texture: GLuint,
    fbo: GLuint,
    pbo: GLuint,
    tex_w: i32,
    tex_h: i32,
    sync: usize,
    width: i32,
    height: i32,
    serial: u64,
    state: State,
}

#[derive(Default)]
pub struct Hiz {
    program: GLuint,
    u_depth: GLint,
    u_size: GLint,
    tile: i32,
    vao: GLuint,
    sampler: GLuint,
    slots: [Slot; SLOTS],
    serial: u64,
    failed: bool,
}

unsafe fn setup(g: &mut Gpu, tile: i32) -> bool {
    if g.hiz.program != 0 && g.hiz.tile == tile {
        return true;
    }
    if g.hiz.failed {
        return false;
    }
    let v = format!("#version 330\n{}", shaders::HIZ_VSH);
    let f = format!("#version 330\n#define TILE {tile}\n{}", shaders::HIZ_FSH);
    let Some(p) = g.compile("depth copy", &v, &f) else {
        g.hiz.failed = true;
        return false;
    };
    let gl = &g.gl;
    let (ud, us) = (g.uniform(p, "Depth"), g.uniform(p, "SourceSize"));
    if g.hiz.program != 0 {
        // Only the window size changed.
        (gl.glDeleteProgram)(g.hiz.program);
        let h = &mut g.hiz;
        (h.program, h.u_depth, h.u_size, h.tile) = (p, ud, us, tile);
        return true;
    }
    let mut vao = 0;
    (gl.glGenVertexArrays)(1, &mut vao);
    let mut sampler = 0;
    (gl.glGenSamplers)(1, &mut sampler);
    (gl.glSamplerParameteri)(sampler, TEXTURE_MIN_FILTER, NEAREST);
    (gl.glSamplerParameteri)(sampler, TEXTURE_MAG_FILTER, NEAREST);
    let h = &mut g.hiz;
    h.program = p;
    h.u_depth = ud;
    h.u_size = us;
    h.tile = tile;
    h.vao = vao;
    h.sampler = sampler;
    for s in h.slots.iter_mut() {
        (gl.glGenBuffers)(1, &mut s.pbo);
        (gl.glGenTextures)(1, &mut s.texture);
        (gl.glGenFramebuffers)(1, &mut s.fbo);
    }
    true
}

/// Draws the small depth copy. Returns the slot it went to, or -1 on failure.
pub unsafe fn capture(g: &mut Gpu, depth: GLuint, width: i32, height: i32) -> i32 {
    let t = Instant::now();
    let tile = ((width + TARGET_WIDTH - 1) / TARGET_WIDTH).max(1);
    if width <= 0 || height <= 0 || !setup(g, tile) {
        if g.error.is_empty() {
            g.error = "depth copy: bad target".into();
        }
        return -1;
    }
    let dw = (width + tile - 1) / tile;
    let dh = (height + tile - 1) / tile;
    let saved = SavedState::save(g, 1, false);
    let gl = &g.gl;
    let h = &mut g.hiz;

    // A free slot, else the oldest one (its result is dropped).
    let mut pick = 0usize;
    let mut best = u64::MAX;
    for (i, s) in h.slots.iter().enumerate() {
        let key = if s.state == State::Free { 0 } else { s.serial + 1 };
        if key < best {
            best = key;
            pick = i;
        }
    }
    let s = &mut h.slots[pick];
    if s.sync != 0 {
        (gl.glDeleteSync)(s.sync as *const _);
        s.sync = 0;
    }
    if s.tex_w != dw || s.tex_h != dh {
        (gl.glActiveTexture)(TEXTURE0);
        (gl.glBindTexture)(TEXTURE_2D, s.texture);
        (gl.glTexParameteri)(TEXTURE_2D, TEXTURE_MIN_FILTER, NEAREST);
        (gl.glTexParameteri)(TEXTURE_2D, TEXTURE_MAG_FILTER, NEAREST);
        (gl.glTexImage2D)(TEXTURE_2D, 0, RGBA8 as i32, dw, dh, 0, BGRA, UNSIGNED_INT_8_8_8_8_REV, std::ptr::null());
        (gl.glBindFramebuffer)(DRAW_FRAMEBUFFER, s.fbo);
        (gl.glFramebufferTexture2D)(DRAW_FRAMEBUFFER, COLOR_ATTACHMENT0, TEXTURE_2D, s.texture, 0);
        (gl.glBindBuffer)(PIXEL_PACK_BUFFER, s.pbo);
        (gl.glBufferData)(PIXEL_PACK_BUFFER, (dw * dh * 4) as isize, std::ptr::null(), STREAM_READ);
        s.tex_w = dw;
        s.tex_h = dh;
    }
    (gl.glBindFramebuffer)(DRAW_FRAMEBUFFER, s.fbo);
    (gl.glViewport)(0, 0, dw, dh);
    (gl.glDisable)(DEPTH_TEST);
    (gl.glDisable)(CULL_FACE);
    (gl.glDisable)(BLEND);
    (gl.glDisable)(SCISSOR_TEST);
    (gl.glDisable)(POLYGON_OFFSET_FILL);
    (gl.glColorMask)(1, 1, 1, 1);
    (gl.glUseProgram)(h.program);
    (gl.glActiveTexture)(TEXTURE0);
    (gl.glBindTexture)(TEXTURE_2D, depth);
    (gl.glBindSampler)(0, h.sampler);
    (gl.glUniform1i)(h.u_depth, 0);
    (gl.glUniform2i)(h.u_size, width, height);
    (gl.glBindVertexArray)(h.vao);
    (gl.glDrawArrays)(TRIANGLES, 0, 3);
    s.width = dw;
    s.height = dh;
    h.serial += 1;
    s.serial = h.serial;
    s.state = State::Drawn;

    saved.restore(g, 1, false);
    g.timings[4] += ms_since(t);
    pick as i32
}

/// Issues the read-back of copies drawn in an earlier frame, then copies the oldest finished one into `out`
/// (one float per texel, bottom row first). Called once at the start of each frame.
pub unsafe fn poll(g: &mut Gpu, out: &mut [f32], info: &mut [i32]) -> bool {
    let gl = &g.gl;
    let h = &mut g.hiz;
    if h.slots.iter().any(|s| s.state == State::Drawn) {
        let mut prev = [0i32; 4];
        (gl.glGetIntegerv)(PIXEL_PACK_BUFFER_BINDING, prev.as_mut_ptr());
        let mut read_fbo = [0i32; 4];
        (gl.glGetIntegerv)(READ_FRAMEBUFFER_BINDING, read_fbo.as_mut_ptr());
        for s in h.slots.iter_mut().filter(|s| s.state == State::Drawn) {
            (gl.glBindFramebuffer)(READ_FRAMEBUFFER, s.fbo);
            (gl.glBindBuffer)(PIXEL_PACK_BUFFER, s.pbo);
            (gl.glPixelStorei)(PACK_ALIGNMENT, 4);
            (gl.glReadPixels)(0, 0, s.width, s.height, BGRA, UNSIGNED_INT_8_8_8_8_REV, std::ptr::null_mut());
            s.sync = (gl.glFenceSync)(SYNC_GPU_COMMANDS_COMPLETE, 0) as usize;
            s.state = State::Reading;
        }
        (gl.glBindFramebuffer)(READ_FRAMEBUFFER, read_fbo[0] as u32);
        (gl.glBindBuffer)(PIXEL_PACK_BUFFER, prev[0] as u32);
    }

    let mut pick = None;
    let mut best = u64::MAX;
    for (i, s) in h.slots.iter().enumerate() {
        if s.state == State::Reading && s.serial < best {
            best = s.serial;
            pick = Some(i);
        }
    }
    let Some(i) = pick else { return false };
    let s = &mut h.slots[i];
    let r = (gl.glClientWaitSync)(s.sync as *const _, 0, 0);
    if r != ALREADY_SIGNALED && r != CONDITION_SATISFIED {
        return false;
    }
    (gl.glDeleteSync)(s.sync as *const _);
    s.sync = 0;
    s.state = State::Free;
    let n = (s.width * s.height) as usize;
    if n > out.len() {
        return false;
    }
    let mut prev = [0i32; 4];
    (gl.glGetIntegerv)(PIXEL_PACK_BUFFER_BINDING, prev.as_mut_ptr());
    (gl.glBindBuffer)(PIXEL_PACK_BUFFER, s.pbo);
    (gl.glGetBufferSubData)(PIXEL_PACK_BUFFER, 0, (n * 4) as isize, out.as_mut_ptr() as *mut _);
    (gl.glBindBuffer)(PIXEL_PACK_BUFFER, prev[0] as u32);
    info[0] = i as i32;
    info[1] = s.width;
    info[2] = s.height;
    true
}

pub unsafe fn reset(g: &mut Gpu) {
    let gl = &g.gl;
    for s in g.hiz.slots.iter_mut() {
        if s.sync != 0 {
            (gl.glDeleteSync)(s.sync as *const _);
            s.sync = 0;
        }
        s.state = State::Free;
    }
}
