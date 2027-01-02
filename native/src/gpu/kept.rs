//! A picture of the land, shown again instead of drawing the land while nothing in it has changed: between two game
//! ticks, as long as the player neither moves nor looks around.

use crate::tune::variant::Variant;
use super::gl::*;
use super::Gpu;
use std::time::{Duration, Instant};

/// One game tick: also while the game is paused, and ticks no longer pass.
const LONGEST: Duration = Duration::from_millis(50);

/// The textures Minecraft draws the world into.
#[derive(Clone, Copy, Default, PartialEq)]
pub struct Target {
    pub color: u32,
    pub depth: u32,
    pub width: i32,
    pub height: i32,
}

/// Everything the picture depends on, besides the list of draws.
#[derive(Clone, Copy, Default, PartialEq)]
pub struct Moment {
    pub target: Target,
    pub sky: u32,
    pub view: [f32; 16],
    pub camera: [f64; 3],
    pub tick: i32,
    /// How many meshes had been sent to the card.
    pub uploads: u64,
    /// The way it is drawn.
    pub variant: Variant,
}

#[derive(Default)]
pub struct Kept {
    last: Moment,
    draws: Vec<i32>,
    /// When the picture was taken, if there is one of this moment.
    taken: Option<Instant>,
    /// How often this moment, and the one before, came back.
    repeats: u32,
    repeats_before: u32,
    textures: [GLuint; 2],
    framebuffers: [GLuint; 2],
    size: (i32, i32),
    /// Set if the card can't copy the picture; the land is then always drawn.
    broken: bool,
}

impl Kept {
    /// Whether the kept picture is still right.
    fn fits(&mut self, moment: &Moment, draws: &[i32]) -> bool {
        if *moment != self.last || draws != self.draws {
            self.last = *moment;
            self.draws.clear();
            self.draws.extend_from_slice(draws);
            self.taken = None;
            self.repeats_before = std::mem::take(&mut self.repeats);
            return false;
        }
        self.repeats += 1;
        self.taken = self.taken.filter(|t| t.elapsed() < LONGEST);
        self.taken.is_some()
    }

    /// Shows the kept picture if it is still right; otherwise the land has to be drawn.
    pub unsafe fn show(&mut self, g: &Gpu, moment: &Moment, draws: &[i32]) -> bool {
        let fits = self.fits(moment, draws);
        if fits {
            self.copy(g, moment.target, false);
        }
        fits
    }

    /// Called once the land has been drawn. Keeping it costs a little: only if it may come back.
    pub unsafe fn keep(&mut self, g: &Gpu, target: Target) {
        if !self.broken && self.repeats + self.repeats_before > 0 {
            self.copy(g, target, true);
            self.taken = (!self.broken).then(Instant::now);
        }
    }

    unsafe fn copy(&mut self, g: &Gpu, target: Target, keeping: bool) {
        let gl = &g.gl;
        let (drawn, read) = (g.get_int(DRAW_FRAMEBUFFER_BINDING), g.get_int(READ_FRAMEBUFFER_BINDING));
        let scissor = (gl.glIsEnabled)(SCISSOR_TEST) != 0;
        (gl.glDisable)(SCISSOR_TEST);
        if self.size != (target.width, target.height) {
            self.resize(g, target);
        }
        attach(g, self.framebuffers[0], target.color, target.depth);
        let from = if keeping { 0 } else { 1 };
        (gl.glBindFramebuffer)(READ_FRAMEBUFFER, self.framebuffers[from]);
        (gl.glBindFramebuffer)(DRAW_FRAMEBUFFER, self.framebuffers[1 - from]);
        let (w, h) = self.size;
        (gl.glBlitFramebuffer)(0, 0, w, h, 0, 0, w, h, COLOR_BUFFER_BIT | DEPTH_BUFFER_BIT, NEAREST as GLenum);
        (gl.glBindFramebuffer)(READ_FRAMEBUFFER, read as u32);
        (gl.glBindFramebuffer)(DRAW_FRAMEBUFFER, drawn as u32);
        if scissor {
            (gl.glEnable)(SCISSOR_TEST);
        }
    }

    unsafe fn resize(&mut self, g: &Gpu, target: Target) {
        let gl = &g.gl;
        self.size = (target.width, target.height);
        if self.framebuffers[0] == 0 {
            (gl.glGenFramebuffers)(2, self.framebuffers.as_mut_ptr());
            (gl.glGenTextures)(2, self.textures.as_mut_ptr());
        }
        let bound = g.get_int(TEXTURE_BINDING_2D) as u32;
        self.allocate(g, self.textures[0], target.color, (RGBA, UNSIGNED_BYTE));
        self.allocate(g, self.textures[1], target.depth, (DEPTH_COMPONENT, FLOAT));
        (gl.glBindTexture)(TEXTURE_2D, bound);
        attach(g, self.framebuffers[1], self.textures[0], self.textures[1]);
        self.broken = (gl.glCheckFramebufferStatus)(DRAW_FRAMEBUFFER) != FRAMEBUFFER_COMPLETE;
    }

    /// Copying depths only works between textures of the very same kind.
    unsafe fn allocate(&self, g: &Gpu, texture: GLuint, like: GLuint, (format, kind): (GLenum, GLenum)) {
        let gl = &g.gl;
        let mut internal = 0;
        (gl.glBindTexture)(TEXTURE_2D, like);
        (gl.glGetTexLevelParameteriv)(TEXTURE_2D, 0, TEXTURE_INTERNAL_FORMAT, &mut internal);
        (gl.glBindTexture)(TEXTURE_2D, texture);
        (gl.glTexParameteri)(TEXTURE_2D, TEXTURE_MAX_LEVEL, 0);
        (gl.glTexImage2D)(TEXTURE_2D, 0, internal, self.size.0, self.size.1, 0, format, kind, std::ptr::null());
    }
}

unsafe fn attach(g: &Gpu, framebuffer: GLuint, color: GLuint, depth: GLuint) {
    let gl = &g.gl;
    (gl.glBindFramebuffer)(DRAW_FRAMEBUFFER, framebuffer);
    (gl.glFramebufferTexture2D)(DRAW_FRAMEBUFFER, COLOR_ATTACHMENT0, TEXTURE_2D, color, 0);
    (gl.glFramebufferTexture2D)(DRAW_FRAMEBUFFER, DEPTH_ATTACHMENT, TEXTURE_2D, depth, 0);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_picture_fits_only_its_own_moment() {
        let mut kept = Kept::default();
        let now = Moment { tick: 1, ..Moment::default() };
        assert!(!kept.fits(&now, &[1, 2]));
        kept.taken = Some(Instant::now());
        assert!(kept.fits(&now, &[1, 2]));
        assert!(!kept.fits(&now, &[1, 3]), "other draws");
        kept.taken = Some(Instant::now());
        assert!(!kept.fits(&Moment { tick: 2, ..now }, &[1, 3]), "another tick");
    }

    #[test]
    fn an_old_picture_is_not_shown() {
        let mut kept = Kept::default();
        kept.fits(&Moment::default(), &[1]);
        kept.taken = Instant::now().checked_sub(LONGEST);
        assert!(!kept.fits(&Moment::default(), &[1]));
    }
}
