//! Everything Thorium does with OpenGL. Runs on Minecraft's render thread only.
//!
//! Minecraft remembers which GL state it set last and skips calls it thinks are redundant, so every
//! function here puts back exactly the state it changed.

pub mod gl;
pub mod hiz;
pub mod kept;
pub mod mirror;
pub mod profiler;
pub mod terrain;
pub mod tiles;

use gl::*;
use std::cell::UnsafeCell;
use std::ffi::c_void;
use std::time::Instant;

pub struct Arena {
    pub buffer: GLuint,
    pub texture: GLuint,
    pub format: GLenum,
    pub bytes: i64,
    /// A bigger buffer being filled a piece at a time while this one is still drawn from.
    next: Option<Next>,
}

struct Next {
    buffer: GLuint,
    bytes: i64,
    copied: i64,
}

pub struct Gpu {
    pub gl: Gl,
    pub has_indirect: bool,
    pub error: String,
    /// What the log should say; Java fetches it.
    notes: Vec<String>,
    pub arenas: Vec<Option<Arena>>,
    /// CPU ms inside our calls since the last read: state, chunk list, draws, uploads, depth copy.
    pub timings: [f64; 5],
    pub profiler: profiler::Profiler,
    pub hiz: hiz::Hiz,
    pub terrain: Option<terrain::Terrain>,
    /// Renderers that run on the processor start on a batch only once it is handed over: this keeps them busy.
    pub hand_over: bool,
    pub on_processor: bool,
}

struct Slot(UnsafeCell<Option<Gpu>>);
unsafe impl Sync for Slot {}
static GPU: Slot = Slot(UnsafeCell::new(None));

pub fn get() -> Option<&'static mut Gpu> {
    unsafe { (*GPU.0.get()).as_mut() }
}

pub fn function_names() -> String {
    NAMES.iter().map(|(n, _)| *n).collect::<Vec<_>>().join("\n")
}

/// 0 ok, i + 1 when required function i is missing, -1 when the table doesn't match.
pub unsafe fn init(addresses: &[usize]) -> i32 {
    if addresses.len() != NAMES.len() {
        return -1;
    }
    match Gl::load(addresses) {
        Err(i) => i as i32 + 1,
        Ok(gl) => {
            let has_indirect = NAMES
                .iter()
                .zip(addresses)
                .any(|((n, _), &a)| *n == "glMultiDrawElementsIndirect" && a != 0);
            *GPU.0.get() = Some(Gpu {
                gl,
                has_indirect,
                error: String::new(),
                notes: Vec::new(),
                arenas: Vec::new(),
                timings: [0.0; 5],
                profiler: profiler::Profiler::default(),
                hiz: hiz::Hiz::default(),
                terrain: None,
                hand_over: false,
            on_processor: false,
            });
            0
        }
    }
}

pub fn ms_since(t: Instant) -> f64 {
    t.elapsed().as_secs_f64() * 1000.0
}

impl Gpu {
    /// The name of the graphics card.
    pub fn renderer(&self) -> String {
        let name = unsafe { (self.gl.glGetString)(gl::RENDERER) };
        if name.is_null() {
            return String::new();
        }
        unsafe { std::ffi::CStr::from_ptr(name as *const std::ffi::c_char) }.to_string_lossy().into_owned()
    }

    pub fn note(&mut self, text: String) {
        self.notes.push(text);
    }

    /// The notes so far, a line each.
    pub fn take_notes(&mut self) -> String {
        std::mem::take(&mut self.notes).join("\n")
    }

    pub unsafe fn get_int(&self, pname: GLenum) -> GLint {
        let mut v = [0i32; 4];
        (self.gl.glGetIntegerv)(pname, v.as_mut_ptr());
        v[0]
    }

    pub unsafe fn get_ints4(&self, pname: GLenum) -> [GLint; 4] {
        let mut v = [0i32; 16];
        (self.gl.glGetIntegerv)(pname, v.as_mut_ptr());
        [v[0], v[1], v[2], v[3]]
    }

    // ------------------------------------------------------------ arenas (one buffer, maybe a buffer texture)

    pub unsafe fn arena_create(&mut self, bytes: i64, format: GLenum) -> i32 {
        let gl = &self.gl;
        let mut buffer = 0;
        (gl.glGenBuffers)(1, &mut buffer);
        (gl.glBindBuffer)(COPY_WRITE_BUFFER, buffer);
        (gl.glBufferData)(COPY_WRITE_BUFFER, bytes.max(16) as isize, std::ptr::null(), DYNAMIC_DRAW);
        (gl.glBindBuffer)(COPY_WRITE_BUFFER, 0);
        let mut texture = 0;
        if format != 0 {
            (gl.glGenTextures)(1, &mut texture);
            self.attach_texture(texture, format, buffer);
        }
        let arena = Arena { buffer, texture, format, bytes: bytes.max(16), next: None };
        if let Some(i) = self.arenas.iter().position(|a| a.is_none()) {
            self.arenas[i] = Some(arena);
            i as i32
        } else {
            self.arenas.push(Some(arena));
            self.arenas.len() as i32 - 1
        }
    }

    unsafe fn attach_texture(&self, texture: GLuint, format: GLenum, buffer: GLuint) {
        let gl = &self.gl;
        let previous = self.get_int(TEXTURE_BINDING_BUFFER) as GLuint;
        (gl.glBindTexture)(TEXTURE_BUFFER, texture);
        (gl.glTexBuffer)(TEXTURE_BUFFER, format, buffer);
        (gl.glBindTexture)(TEXTURE_BUFFER, previous);
    }

    pub fn arena(&self, handle: i32) -> Option<&Arena> {
        self.arenas.get(handle as usize).and_then(|a| a.as_ref())
    }

    pub unsafe fn arena_grow(&mut self, handle: i32, old_bytes: i64, new_bytes: i64) {
        if self.arena(handle).and_then(|a| a.next.as_ref()).is_some_and(|n| n.bytes >= new_bytes) {
            self.arena_grow_step(handle, i64::MAX);
            return;
        }
        let t = Instant::now();
        let Some(Some(a)) = self.arenas.get_mut(handle as usize) else { return };
        if let Some(n) = a.next.take() {
            (self.gl.glDeleteBuffers)(1, &n.buffer);
        }
        let (old, texture, format) = (a.buffer, a.texture, a.format);
        let gl = &self.gl;
        let mut buffer = 0;
        (gl.glGenBuffers)(1, &mut buffer);
        (gl.glBindBuffer)(COPY_WRITE_BUFFER, buffer);
        (gl.glBufferData)(COPY_WRITE_BUFFER, new_bytes.max(16) as isize, std::ptr::null(), DYNAMIC_DRAW);
        (gl.glBindBuffer)(COPY_READ_BUFFER, old);
        let copy = old_bytes.min(new_bytes).min(a.bytes);
        if copy > 0 {
            (gl.glCopyBufferSubData)(COPY_READ_BUFFER, COPY_WRITE_BUFFER, 0, 0, copy as isize);
        }
        (gl.glBindBuffer)(COPY_READ_BUFFER, 0);
        (gl.glBindBuffer)(COPY_WRITE_BUFFER, 0);
        (gl.glDeleteBuffers)(1, &old);
        if texture != 0 {
            self.attach_texture(texture, format, buffer);
        }
        let a = self.arenas[handle as usize].as_mut().unwrap();
        a.buffer = buffer;
        a.bytes = new_bytes.max(16);
        self.timings[3] += ms_since(t);
    }

    /// Starts moving an arena (without a texture) to a bigger buffer; arena_grow_step does the copying.
    pub unsafe fn arena_grow_begin(&mut self, handle: i32, new_bytes: i64) {
        let Some(Some(a)) = self.arenas.get_mut(handle as usize) else { return };
        if a.next.is_some() || a.texture != 0 || new_bytes <= a.bytes {
            return;
        }
        let gl = &self.gl;
        let mut buffer = 0;
        (gl.glGenBuffers)(1, &mut buffer);
        (gl.glBindBuffer)(COPY_WRITE_BUFFER, buffer);
        (gl.glBufferData)(COPY_WRITE_BUFFER, new_bytes as isize, std::ptr::null(), DYNAMIC_DRAW);
        (gl.glBindBuffer)(COPY_WRITE_BUFFER, 0);
        a.next = Some(Next { buffer, bytes: new_bytes, copied: 0 });
    }

    /// Copies up to max_bytes more. Returns true once the bigger buffer has taken over.
    pub unsafe fn arena_grow_step(&mut self, handle: i32, max_bytes: i64) -> bool {
        let t = Instant::now();
        let Some(Some(a)) = self.arenas.get_mut(handle as usize) else { return false };
        let Some(n) = a.next.as_mut() else { return false };
        let gl = &self.gl;
        let count = max_bytes.min(a.bytes - n.copied);
        if count > 0 {
            (gl.glBindBuffer)(COPY_READ_BUFFER, a.buffer);
            (gl.glBindBuffer)(COPY_WRITE_BUFFER, n.buffer);
            (gl.glCopyBufferSubData)(COPY_READ_BUFFER, COPY_WRITE_BUFFER, n.copied as isize, n.copied as isize, count as isize);
            (gl.glBindBuffer)(COPY_READ_BUFFER, 0);
            (gl.glBindBuffer)(COPY_WRITE_BUFFER, 0);
            n.copied += count;
        }
        let done = n.copied >= a.bytes;
        if done {
            let n = a.next.take().unwrap();
            (gl.glDeleteBuffers)(1, &a.buffer);
            a.buffer = n.buffer;
            a.bytes = n.bytes;
        }
        self.timings[3] += ms_since(t);
        done
    }

    pub unsafe fn arena_upload(&mut self, handle: i32, offset: i64, data: *const c_void, bytes: i64) {
        let t = Instant::now();
        let Some(a) = self.arena(handle) else { return };
        if bytes <= 0 || offset < 0 || offset + bytes > a.bytes {
            return;
        }
        let gl = &self.gl;
        (gl.glBindBuffer)(COPY_WRITE_BUFFER, a.buffer);
        (gl.glBufferSubData)(COPY_WRITE_BUFFER, offset as isize, bytes as isize, data);
        if let Some(n) = a.next.as_ref().filter(|n| offset < n.copied) {
            // This part has been moved already: change it there too.
            (gl.glBindBuffer)(COPY_WRITE_BUFFER, n.buffer);
            (gl.glBufferSubData)(COPY_WRITE_BUFFER, offset as isize, bytes as isize, data);
        }
        (gl.glBindBuffer)(COPY_WRITE_BUFFER, 0);
        self.timings[3] += ms_since(t);
    }

    pub unsafe fn arena_fill(&mut self, handle: i32, offset_units: i64, units: i64, unit_bytes: i32, word: i32) {
        let Some(a) = self.arena(handle) else { return };
        let start = offset_units * unit_bytes as i64;
        let end = (start + units * unit_bytes as i64).min(a.bytes);
        if end <= start {
            return;
        }
        const CHUNK: i64 = 1 << 22;
        let words = vec![word; (CHUNK.min(end - start) / 4) as usize + 1];
        let mut at = start;
        while at < end {
            let n = CHUNK.min(end - at);
            self.arena_upload(handle, at, words.as_ptr() as *const c_void, n);
            at += n;
        }
    }

    pub unsafe fn arena_destroy(&mut self, handle: i32) {
        if let Some(slot) = self.arenas.get_mut(handle as usize) {
            if let Some(a) = slot.take() {
                (self.gl.glDeleteBuffers)(1, &a.buffer);
                if let Some(n) = &a.next {
                    (self.gl.glDeleteBuffers)(1, &n.buffer);
                }
                if a.texture != 0 {
                    (self.gl.glDeleteTextures)(1, &a.texture);
                }
            }
        }
    }

    // ------------------------------------------------------------ shaders

    pub unsafe fn compile(&mut self, name: &str, vertex: &str, fragment: &str) -> Option<GLuint> {
        let gl = &self.gl;
        let mut shaders = [0u32; 2];
        for (i, (kind, src)) in [(VERTEX_SHADER, vertex), (FRAGMENT_SHADER, fragment)].iter().enumerate() {
            let s = (gl.glCreateShader)(*kind);
            let ptr = src.as_ptr();
            let len = src.len() as GLint;
            (gl.glShaderSource)(s, 1, &ptr, &len);
            (gl.glCompileShader)(s);
            let mut ok = 0;
            (gl.glGetShaderiv)(s, COMPILE_STATUS, &mut ok);
            if ok == 0 {
                let log = self.shader_log(s, false);
                (gl.glDeleteShader)(s);
                if i == 1 {
                    (gl.glDeleteShader)(shaders[0]);
                }
                self.error = format!("Failed to compile Thorium shader {name}: {log}");
                return None;
            }
            shaders[i] = s;
        }
        let p = (gl.glCreateProgram)();
        (gl.glAttachShader)(p, shaders[0]);
        (gl.glAttachShader)(p, shaders[1]);
        (gl.glLinkProgram)(p);
        (gl.glDeleteShader)(shaders[0]);
        (gl.glDeleteShader)(shaders[1]);
        let mut ok = 0;
        (gl.glGetProgramiv)(p, LINK_STATUS, &mut ok);
        if ok == 0 {
            let log = self.shader_log(p, true);
            (gl.glDeleteProgram)(p);
            self.error = format!("Failed to link Thorium program {name}: {log}");
            return None;
        }
        Some(p)
    }

    unsafe fn shader_log(&self, object: GLuint, program: bool) -> String {
        let gl = &self.gl;
        let mut len = 0;
        if program {
            (gl.glGetProgramiv)(object, INFO_LOG_LENGTH, &mut len);
        } else {
            (gl.glGetShaderiv)(object, INFO_LOG_LENGTH, &mut len);
        }
        let mut buf = vec![0u8; len.max(1) as usize];
        let mut written = 0;
        if program {
            (gl.glGetProgramInfoLog)(object, buf.len() as i32, &mut written, buf.as_mut_ptr());
        } else {
            (gl.glGetShaderInfoLog)(object, buf.len() as i32, &mut written, buf.as_mut_ptr());
        }
        buf.truncate(written.max(0) as usize);
        String::from_utf8_lossy(&buf).into_owned()
    }

    pub unsafe fn uniform(&self, program: GLuint, name: &str) -> GLint {
        let c = format!("{name}\0");
        (self.gl.glGetUniformLocation)(program, c.as_ptr())
    }
}

/// GL state that our draws change, saved before and put back after.
pub struct SavedState {
    program: GLint,
    vao: GLint,
    array_buffer: GLint,
    indirect: GLint,
    draw_fbo: GLint,
    read_fbo: GLint,
    viewport: [GLint; 4],
    active_texture: GLint,
    tex2d: [GLint; 7],
    texbuf: [GLint; 7],
    samplers: [GLint; 7],
    depth_test: bool,
    depth_func: GLint,
    depth_mask: GLboolean,
    cull: bool,
    blend: bool,
    blend_funcs: [GLint; 4],
    color_mask: [GLboolean; 4],
    polygon_offset: bool,
    scissor: bool,
    pack_buffer: GLint,
}

impl SavedState {
    pub fn draw_fbo(&self) -> GLint {
        self.draw_fbo
    }

    pub unsafe fn save(g: &Gpu, units: usize, indirect: bool) -> SavedState {
        let gl = &g.gl;
        let active = g.get_int(ACTIVE_TEXTURE);
        let mut tex2d = [0; 7];
        let mut texbuf = [0; 7];
        let mut samplers = [0; 7];
        for u in 0..units {
            (gl.glActiveTexture)(TEXTURE0 + u as u32);
            tex2d[u] = g.get_int(TEXTURE_BINDING_2D);
            texbuf[u] = g.get_int(TEXTURE_BINDING_BUFFER);
            samplers[u] = g.get_int(SAMPLER_BINDING);
        }
        (gl.glActiveTexture)(active as u32);
        let mut depth_mask = 0u8;
        (gl.glGetBooleanv)(DEPTH_WRITEMASK, &mut depth_mask);
        let mut color_mask = [0u8; 16];
        (gl.glGetBooleanv)(COLOR_WRITEMASK, color_mask.as_mut_ptr());
        SavedState {
            program: g.get_int(CURRENT_PROGRAM),
            vao: g.get_int(VERTEX_ARRAY_BINDING),
            array_buffer: g.get_int(ARRAY_BUFFER_BINDING),
            indirect: if indirect { g.get_int(DRAW_INDIRECT_BUFFER_BINDING) } else { 0 },
            draw_fbo: g.get_int(DRAW_FRAMEBUFFER_BINDING),
            read_fbo: g.get_int(READ_FRAMEBUFFER_BINDING),
            viewport: g.get_ints4(VIEWPORT),
            active_texture: active,
            tex2d,
            texbuf,
            samplers,
            depth_test: (gl.glIsEnabled)(DEPTH_TEST) != 0,
            depth_func: g.get_int(DEPTH_FUNC),
            depth_mask,
            cull: (gl.glIsEnabled)(CULL_FACE) != 0,
            blend: (gl.glIsEnabled)(BLEND) != 0,
            blend_funcs: [
                g.get_int(BLEND_SRC_RGB),
                g.get_int(BLEND_DST_RGB),
                g.get_int(BLEND_SRC_ALPHA),
                g.get_int(BLEND_DST_ALPHA),
            ],
            color_mask: [color_mask[0], color_mask[1], color_mask[2], color_mask[3]],
            polygon_offset: (gl.glIsEnabled)(POLYGON_OFFSET_FILL) != 0,
            scissor: (gl.glIsEnabled)(SCISSOR_TEST) != 0,
            pack_buffer: g.get_int(PIXEL_PACK_BUFFER_BINDING),
        }
    }

    pub unsafe fn restore(&self, g: &Gpu, units: usize, indirect: bool) {
        let gl = &g.gl;
        let set = |cap: GLenum, on: bool| if on { (gl.glEnable)(cap) } else { (gl.glDisable)(cap) };
        (gl.glUseProgram)(self.program as u32);
        (gl.glBindVertexArray)(self.vao as u32);
        (gl.glBindBuffer)(ARRAY_BUFFER, self.array_buffer as u32);
        if indirect {
            (gl.glBindBuffer)(DRAW_INDIRECT_BUFFER, self.indirect as u32);
        }
        (gl.glBindBuffer)(PIXEL_PACK_BUFFER, self.pack_buffer as u32);
        (gl.glBindFramebuffer)(DRAW_FRAMEBUFFER, self.draw_fbo as u32);
        (gl.glBindFramebuffer)(READ_FRAMEBUFFER, self.read_fbo as u32);
        let v = self.viewport;
        (gl.glViewport)(v[0], v[1], v[2], v[3]);
        for u in 0..units {
            (gl.glActiveTexture)(TEXTURE0 + u as u32);
            (gl.glBindTexture)(TEXTURE_2D, self.tex2d[u] as u32);
            (gl.glBindTexture)(TEXTURE_BUFFER, self.texbuf[u] as u32);
            (gl.glBindSampler)(u as u32, self.samplers[u] as u32);
        }
        (gl.glActiveTexture)(self.active_texture as u32);
        set(DEPTH_TEST, self.depth_test);
        (gl.glDepthFunc)(self.depth_func as u32);
        (gl.glDepthMask)(self.depth_mask);
        set(CULL_FACE, self.cull);
        set(BLEND, self.blend);
        let b = self.blend_funcs;
        (gl.glBlendFuncSeparate)(b[0] as u32, b[1] as u32, b[2] as u32, b[3] as u32);
        let c = self.color_mask;
        (gl.glColorMask)(c[0], c[1], c[2], c[3]);
        set(POLYGON_OFFSET_FILL, self.polygon_offset);
        set(SCISSOR_TEST, self.scissor);
    }
}
