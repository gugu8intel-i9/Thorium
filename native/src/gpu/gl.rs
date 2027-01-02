//! OpenGL function table. Java looks every name up through LWJGL and hands us the addresses.
#![allow(non_snake_case, dead_code)]

use std::ffi::c_void;

pub type GLenum = u32;
pub type GLuint = u32;
pub type GLint = i32;
pub type GLsizei = i32;
pub type GLboolean = u8;
pub type GLfloat = f32;
pub type GLintptr = isize;
pub type GLsizeiptr = isize;

pub const TEXTURE_2D: GLenum = 0x0DE1;
pub const TEXTURE_BUFFER: GLenum = 0x8C2A;
pub const TEXTURE_BINDING_2D: GLenum = 0x8069;
pub const TEXTURE_BINDING_BUFFER: GLenum = 0x8C2C;
pub const ACTIVE_TEXTURE: GLenum = 0x84E0;
pub const TEXTURE0: GLenum = 0x84C0;
pub const SAMPLER_BINDING: GLenum = 0x8919;
pub const CURRENT_PROGRAM: GLenum = 0x8B8D;
pub const VERTEX_ARRAY_BINDING: GLenum = 0x85B5;
pub const ARRAY_BUFFER: GLenum = 0x8892;
pub const ARRAY_BUFFER_BINDING: GLenum = 0x8894;
pub const ELEMENT_ARRAY_BUFFER: GLenum = 0x8893;
pub const COPY_READ_BUFFER: GLenum = 0x8F36;
pub const COPY_WRITE_BUFFER: GLenum = 0x8F37;
pub const PIXEL_PACK_BUFFER: GLenum = 0x88EB;
pub const PIXEL_PACK_BUFFER_BINDING: GLenum = 0x88ED;
pub const PIXEL_UNPACK_BUFFER: GLenum = 0x88EC;
pub const PIXEL_UNPACK_BUFFER_BINDING: GLenum = 0x88EF;
pub const UNIFORM_BUFFER: GLenum = 0x8A11;
pub const DRAW_INDIRECT_BUFFER: GLenum = 0x8F3F;
pub const DRAW_INDIRECT_BUFFER_BINDING: GLenum = 0x8F43;
pub const STATIC_DRAW: GLenum = 0x88E4;
pub const DYNAMIC_DRAW: GLenum = 0x88E8;
pub const STREAM_DRAW: GLenum = 0x88E0;
pub const STREAM_READ: GLenum = 0x88E1;
pub const FRAMEBUFFER: GLenum = 0x8D40;
pub const READ_FRAMEBUFFER: GLenum = 0x8CA8;
pub const DRAW_FRAMEBUFFER: GLenum = 0x8CA9;
pub const DRAW_FRAMEBUFFER_BINDING: GLenum = 0x8CA6;
pub const READ_FRAMEBUFFER_BINDING: GLenum = 0x8CAA;
pub const COLOR_ATTACHMENT0: GLenum = 0x8CE0;
pub const FRAMEBUFFER_ATTACHMENT_OBJECT_NAME: GLenum = 0x8CD1;
pub const FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE: GLenum = 0x8CD0;
pub const DEPTH_ATTACHMENT: GLenum = 0x8D00;
pub const VIEWPORT: GLenum = 0x0BA2;
pub const DEPTH_TEST: GLenum = 0x0B71;
pub const DEPTH_FUNC: GLenum = 0x0B74;
pub const DEPTH_WRITEMASK: GLenum = 0x0B72;
pub const CULL_FACE: GLenum = 0x0B44;
pub const BLEND: GLenum = 0x0BE2;
pub const SCISSOR_TEST: GLenum = 0x0C11;
pub const POLYGON_OFFSET_FILL: GLenum = 0x8037;
pub const COLOR_WRITEMASK: GLenum = 0x0C23;
pub const BLEND_SRC_RGB: GLenum = 0x80C9;
pub const BLEND_DST_RGB: GLenum = 0x80C8;
pub const BLEND_SRC_ALPHA: GLenum = 0x80CB;
pub const BLEND_DST_ALPHA: GLenum = 0x80CA;
pub const GEQUAL: GLenum = 0x0206;
pub const SRC_ALPHA: GLenum = 0x0302;
pub const ONE_MINUS_SRC_ALPHA: GLenum = 0x0303;
pub const ONE: GLenum = 1;
pub const TRIANGLES: GLenum = 0x0004;
pub const UNSIGNED_INT: GLenum = 0x1405;
pub const INT: GLenum = 0x1404;
pub const UNSIGNED_BYTE: GLenum = 0x1401;
pub const RGBA8: GLenum = 0x8058;
pub const RGBA: GLenum = 0x1908;
pub const BGRA: GLenum = 0x80E1;
pub const UNSIGNED_INT_8_8_8_8_REV: GLenum = 0x8367;
pub const PACK_ALIGNMENT: GLenum = 0x0D05;
pub const PACK_ROW_LENGTH: GLenum = 0x0D02;
pub const TEXTURE_MIN_FILTER: GLenum = 0x2801;
pub const TEXTURE_MAG_FILTER: GLenum = 0x2800;
pub const TEXTURE_WRAP_S: GLenum = 0x2802;
pub const TEXTURE_WRAP_T: GLenum = 0x2803;
pub const TEXTURE_MAX_ANISOTROPY: GLenum = 0x84FE;
pub const NEAREST: GLint = 0x2600;
pub const LINEAR: GLint = 0x2601;
pub const NEAREST_MIPMAP_LINEAR: GLint = 0x2702;
pub const NEAREST_MIPMAP_NEAREST: GLint = 0x2700;
pub const LINEAR_MIPMAP_LINEAR: GLint = 0x2703;
pub const CLAMP_TO_EDGE: GLint = 0x812F;
pub const VERTEX_SHADER: GLenum = 0x8B31;
pub const FRAGMENT_SHADER: GLenum = 0x8B30;
pub const COMPILE_STATUS: GLenum = 0x8B81;
pub const LINK_STATUS: GLenum = 0x8B82;
pub const INFO_LOG_LENGTH: GLenum = 0x8B84;
pub const RENDERER: GLenum = 0x1F01;
pub const VERSION: GLenum = 0x1F02;
pub const TIME_ELAPSED: GLenum = 0x88BF;
pub const TEXTURE_2D_ARRAY: GLenum = 0x8C1A;
pub const REPEAT: GLint = 0x2901;
pub const QUERY_RESULT: GLenum = 0x8866;
pub const QUERY_RESULT_AVAILABLE: GLenum = 0x8867;
pub const SYNC_GPU_COMMANDS_COMPLETE: GLenum = 0x9117;
pub const ALREADY_SIGNALED: GLenum = 0x911A;
pub const CONDITION_SATISFIED: GLenum = 0x911C;
pub const COLOR_BUFFER_BIT: u32 = 0x4000;
pub const FRAMEBUFFER_COMPLETE: GLenum = 0x8CD5;

pub const DEPTH_BUFFER_BIT: u32 = 0x100;
pub const MAX_TEXTURE_BUFFER_SIZE: GLenum = 0x8C2B;
pub const MAX_ARRAY_TEXTURE_LAYERS: GLenum = 0x88FF;
pub const TEXTURE_MAX_LEVEL: GLenum = 0x813D;
pub const TEXTURE_INTERNAL_FORMAT: GLenum = 0x1003;
pub const FLOAT: GLenum = 0x1406;
pub const DEPTH_COMPONENT: GLenum = 0x1902;
pub const RGBA32F: GLenum = 0x8814;
pub const RGBA32UI: GLenum = 0x8D70;
pub const RGBA32I: GLenum = 0x8D82;

macro_rules! gl_table {
    ($( $req:literal $name:ident : fn($($arg:ty),*) $(-> $ret:ty)? ; )*) => {
        pub struct Gl { $( pub $name: unsafe extern "system" fn($($arg),*) $(-> $ret)?, )* }
        pub const NAMES: &[(&str, bool)] = &[ $( (stringify!($name), $req), )* ];
        impl Gl {
            /// None and the index of the first missing required function, or the table.
            pub unsafe fn load(addresses: &[usize]) -> Result<Gl, usize> {
                let mut i = 0usize;
                $(
                    let a = addresses[i];
                    if a == 0 && $req { return Err(i); }
                    let $name = if a == 0 { missing as *const () as usize } else { a };
                    i += 1;
                )*
                let _ = i;
                Ok(Gl { $( $name: std::mem::transmute::<usize, unsafe extern "system" fn($($arg),*) $(-> $ret)?>($name), )* })
            }
        }
    };
}

unsafe extern "system" fn missing() {}

gl_table! {
    true glGetIntegerv: fn(GLenum, *mut GLint);
    true glGetString: fn(GLenum) -> *const u8;
    true glGetError: fn() -> GLenum;
    true glEnable: fn(GLenum);
    true glDisable: fn(GLenum);
    true glIsEnabled: fn(GLenum) -> GLboolean;
    true glDepthFunc: fn(GLenum);
    true glDepthMask: fn(GLboolean);
    true glColorMask: fn(GLboolean, GLboolean, GLboolean, GLboolean);
    true glGetBooleanv: fn(GLenum, *mut GLboolean);
    true glBlendFuncSeparate: fn(GLenum, GLenum, GLenum, GLenum);
    true glViewport: fn(GLint, GLint, GLsizei, GLsizei);
    true glActiveTexture: fn(GLenum);
    true glBindTexture: fn(GLenum, GLuint);
    true glGenTextures: fn(GLsizei, *mut GLuint);
    true glDeleteTextures: fn(GLsizei, *const GLuint);
    true glTexParameteri: fn(GLenum, GLenum, GLint);
    true glTexImage2D: fn(GLenum, GLint, GLint, GLsizei, GLsizei, GLint, GLenum, GLenum, *const c_void);
    true glTexBuffer: fn(GLenum, GLenum, GLuint);
    true glGenBuffers: fn(GLsizei, *mut GLuint);
    true glDeleteBuffers: fn(GLsizei, *const GLuint);
    true glBindBuffer: fn(GLenum, GLuint);
    true glBufferData: fn(GLenum, GLsizeiptr, *const c_void, GLenum);
    true glBufferSubData: fn(GLenum, GLintptr, GLsizeiptr, *const c_void);
    true glCopyBufferSubData: fn(GLenum, GLenum, GLintptr, GLintptr, GLsizeiptr);
    true glGetBufferSubData: fn(GLenum, GLintptr, GLsizeiptr, *mut c_void);
    true glBindBufferRange: fn(GLenum, GLuint, GLuint, GLintptr, GLsizeiptr);
    true glGenVertexArrays: fn(GLsizei, *mut GLuint);
    true glDeleteVertexArrays: fn(GLsizei, *const GLuint);
    true glBindVertexArray: fn(GLuint);
    true glVertexAttribIPointer: fn(GLuint, GLint, GLenum, GLsizei, *const c_void);
    true glVertexAttribPointer: fn(GLuint, GLint, GLenum, GLboolean, GLsizei, *const c_void);
    true glEnableVertexAttribArray: fn(GLuint);
    true glDisableVertexAttribArray: fn(GLuint);
    true glCreateShader: fn(GLenum) -> GLuint;
    true glShaderSource: fn(GLuint, GLsizei, *const *const u8, *const GLint);
    true glCompileShader: fn(GLuint);
    true glGetShaderiv: fn(GLuint, GLenum, *mut GLint);
    true glGetShaderInfoLog: fn(GLuint, GLsizei, *mut GLsizei, *mut u8);
    true glDeleteShader: fn(GLuint);
    true glCreateProgram: fn() -> GLuint;
    true glAttachShader: fn(GLuint, GLuint);
    true glBindAttribLocation: fn(GLuint, GLuint, *const u8);
    true glLinkProgram: fn(GLuint);
    true glGetProgramiv: fn(GLuint, GLenum, *mut GLint);
    true glGetProgramInfoLog: fn(GLuint, GLsizei, *mut GLsizei, *mut u8);
    true glDeleteProgram: fn(GLuint);
    true glUseProgram: fn(GLuint);
    true glGetUniformLocation: fn(GLuint, *const u8) -> GLint;
    true glUniform1i: fn(GLint, GLint);
    true glUniform1f: fn(GLint, GLfloat);
    true glUniform2f: fn(GLint, GLfloat, GLfloat);
    true glUniform2i: fn(GLint, GLint, GLint);
    true glUniform3i: fn(GLint, GLint, GLint, GLint);
    true glUniform3f: fn(GLint, GLfloat, GLfloat, GLfloat);
    true glUniformMatrix4fv: fn(GLint, GLsizei, GLboolean, *const GLfloat);
    true glGetUniformBlockIndex: fn(GLuint, *const u8) -> GLuint;
    true glUniformBlockBinding: fn(GLuint, GLuint, GLuint);
    true glGenSamplers: fn(GLsizei, *mut GLuint);
    true glDeleteSamplers: fn(GLsizei, *const GLuint);
    true glSamplerParameteri: fn(GLuint, GLenum, GLint);
    true glSamplerParameterf: fn(GLuint, GLenum, GLfloat);
    true glBindSampler: fn(GLuint, GLuint);
    true glGenFramebuffers: fn(GLsizei, *mut GLuint);
    true glDeleteFramebuffers: fn(GLsizei, *const GLuint);
    true glBindFramebuffer: fn(GLenum, GLuint);
    true glFramebufferTexture2D: fn(GLenum, GLenum, GLenum, GLuint, GLint);
    true glCheckFramebufferStatus: fn(GLenum) -> GLenum;
    true glGetFramebufferAttachmentParameteriv: fn(GLenum, GLenum, GLenum, *mut GLint);
    true glBlitFramebuffer: fn(GLint, GLint, GLint, GLint, GLint, GLint, GLint, GLint, u32, GLenum);
    true glGetTexLevelParameteriv: fn(GLenum, GLint, GLenum, *mut GLint);
    true glTexImage3D: fn(GLenum, GLint, GLint, GLsizei, GLsizei, GLsizei, GLint, GLenum, GLenum, *const c_void);
    true glCopyTexSubImage3D: fn(GLenum, GLint, GLint, GLint, GLint, GLint, GLint, GLsizei, GLsizei);
    true glDrawArrays: fn(GLenum, GLint, GLsizei);
    true glFlush: fn();
    true glFinish: fn();
    true glDrawElements: fn(GLenum, GLsizei, GLenum, *const c_void);
    true glMultiDrawElementsBaseVertex: fn(GLenum, *const GLsizei, GLenum, *const *const c_void, GLsizei, *const GLint);
    true glReadPixels: fn(GLint, GLint, GLsizei, GLsizei, GLenum, GLenum, *mut c_void);
    true glPixelStorei: fn(GLenum, GLint);
    true glFenceSync: fn(GLenum, u32) -> *const c_void;
    true glDeleteSync: fn(*const c_void);
    true glClientWaitSync: fn(*const c_void, u32, u64) -> GLenum;
    true glGenQueries: fn(GLsizei, *mut GLuint);
    true glDeleteQueries: fn(GLsizei, *const GLuint);
    true glBeginQuery: fn(GLenum, GLuint);
    true glEndQuery: fn(GLenum);
    true glGetQueryObjectiv: fn(GLuint, GLenum, *mut GLint);
    true glGetQueryObjecti64v: fn(GLuint, GLenum, *mut i64);
    false glMultiDrawElementsIndirect: fn(GLenum, GLenum, *const c_void, GLsizei, GLsizei);
}
