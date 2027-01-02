//! Finds what is hidden behind the land, from how deep the view was: as the card drew it a few frames ago, or as the
//! processor draws it roughly for this very frame.

use crate::cull::{Pyramid, Window};
use crate::gpu::{hiz, Gpu};
use crate::kernels;
use crate::raster;

/// Things nearer than this are never counted as hidden.
const NEAR: f64 = 3.0;
const MOST_CAMERA_DRIFT: f64 = 4.0;
const MOST_PIXELS: usize = 1 << 20;
/// With the camera at rest the picture stays the same, so only every few frames is it taken again (for block changes).
const REST_FRAMES: u32 = 4;
const RASTER_SIZE: (usize, usize) = (256, 144);
const MOST_RASTER_FACES: usize = 16_384;

/// Where a picture was taken from.
#[derive(Clone, Copy, Default, PartialEq)]
pub struct Eye {
    pub matrix: [f32; 16],
    pub camera: [f64; 3],
    /// Whether depth goes from 0 to 1 instead of from -1 to 1.
    pub zero_to_one: bool,
}

/// A picture of depths and smaller copies of it, each pixel the farthest of the four it stands for.
#[derive(Default)]
struct Depths {
    data: Vec<f32>,
    widths: Vec<i32>,
    heights: Vec<i32>,
    offsets: Vec<i32>,
    eye: Eye,
    valid: bool,
}

impl Depths {
    /// Makes room for a picture of this size and its smaller copies.
    fn resize(&mut self, width: usize, height: usize) {
        if self.widths.first() == Some(&(width as i32)) && self.heights.first() == Some(&(height as i32)) {
            return;
        }
        self.widths.clear();
        self.heights.clear();
        self.offsets.clear();
        let (mut w, mut h, mut at) = (width as i32, height as i32, 0);
        loop {
            self.widths.push(w);
            self.heights.push(h);
            self.offsets.push(at);
            at += w * h;
            if w <= 1 && h <= 1 {
                break;
            }
            (w, h) = ((w + 1) / 2, (h + 1) / 2);
        }
        self.data = vec![0.0; at as usize];
    }

    /// Call once the picture itself is in place.
    fn finish(&mut self, eye: Eye) {
        kernels::pyramid_build(&mut self.data, &self.widths, &self.heights, &self.offsets);
        self.eye = eye;
        self.valid = true;
    }

    fn pyramid(&self) -> Pyramid<'_> {
        Pyramid {
            data: &self.data,
            widths: &self.widths,
            heights: &self.heights,
            offsets: &self.offsets,
            m: &self.eye.matrix,
            zero_to_one: self.eye.zero_to_one,
        }
    }
}

/// What the player's settings ask for.
#[derive(Clone, Copy, Default)]
pub struct Wishes {
    pub enabled: bool,
    /// Draw the land roughly on the processor instead of reading the card's picture back.
    pub raster: bool,
    /// Settings are being compared: standing still must cost what moving does.
    pub comparing: bool,
}

#[derive(Default)]
pub struct Occlusion {
    depths: Depths,
    eye: Eye,
    wishes: Wishes,
    /// Where each picture that is still on its way was taken from.
    captured: [Eye; hiz::SLOTS],
    readback: Vec<f32>,
    last_eye: Option<Eye>,
    started: bool,
    failed: bool,
    captures: u32,
    rested: u32,
}

impl Occlusion {
    /// Takes this frame's view, and any picture that is ready.
    pub unsafe fn begin(&mut self, g: Option<&mut Gpu>, eye: Eye, wishes: Wishes) {
        self.eye = eye;
        self.wishes = wishes;
        self.started = true;
        let drift = super::place::distance_sq(eye.camera, self.depths.eye.camera);
        self.depths.valid &= drift <= MOST_CAMERA_DRIFT * MOST_CAMERA_DRIFT;
        if let Some(g) = g.filter(|_| wishes.enabled && !wishes.raster) {
            self.readback.resize(MOST_PIXELS, 0.0);
            let mut info = [0; 3];
            while hiz::poll(g, &mut self.readback, &mut info) {
                let (w, h) = (info[1] as usize, info[2] as usize);
                self.depths.resize(w, h);
                self.depths.data[..w * h].copy_from_slice(&self.readback[..w * h]);
                self.depths.finish(self.captured[info[0] as usize]);
            }
        }
    }

    pub fn has_data(&self) -> bool {
        self.depths.valid && self.wishes.enabled
    }

    /// What to test against, if there is anything.
    pub fn window(&self) -> Option<Window<'_>> {
        let (origin, camera) = (self.depths.eye.camera, self.eye.camera);
        self.has_data().then(|| Window { pyramid: self.depths.pyramid(), origin, camera, near: NEAR })
    }

    /// Starts over, for a new world.
    pub unsafe fn reset(&mut self, g: Option<&mut Gpu>) {
        self.depths.valid = false;
        self.last_eye = None;
        if let Some(g) = g {
            hiz::reset(g);
        }
    }

    /// Has the card copy a small version of this frame's depths back. False when it can't.
    pub unsafe fn capture(&mut self, g: &mut Gpu, depth: u32, width: i32, height: i32) -> bool {
        if self.failed || !self.wishes.enabled || self.wishes.raster || !std::mem::take(&mut self.started) || self.resting() {
            return true;
        }
        let slot = hiz::capture(g, depth, width, height);
        if slot < 0 {
            self.failed = true;
            self.depths.valid = false;
            return false;
        }
        self.captured[slot as usize] = self.eye;
        true
    }

    /// Draws the solid faces of these sections, which come nearest first, and makes them the picture to test against.
    pub fn raster<'a>(&mut self, sections: impl Iterator<Item = ([i32; 3], &'a [u32])>) {
        if !self.wishes.enabled || !self.wishes.raster || self.resting() {
            return;
        }
        let (width, height) = RASTER_SIZE;
        self.depths.resize(width, height);
        let depth = &mut self.depths.data[..width * height];
        let mut target = raster::Target { depth, width, height, zero_to_one: self.eye.zero_to_one };
        let mut left = MOST_RASTER_FACES;
        let nearest = sections.take_while(|(_, faces)| {
            let fits = faces.len() <= left;
            left = left.saturating_sub(faces.len());
            fits
        });
        raster::draw(&mut target, &self.eye.matrix, self.eye.camera, nearest);
        self.depths.finish(self.eye);
    }

    fn resting(&mut self) -> bool {
        if !self.depths.valid || self.wishes.comparing {
            return false;
        }
        if self.last_eye != Some(self.eye) {
            self.last_eye = Some(self.eye);
            self.captures = 0;
        }
        // The first few at a new spot are all taken, so the culling settles at once.
        self.captures += 1;
        if self.captures > REST_FRAMES {
            self.rested += 1;
            if self.rested < REST_FRAMES {
                return true;
            }
        }
        self.rested = 0;
        false
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A square 90 degree view along -z.
    const AHEAD: [f32; 16] = [1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 0., -1., 0., 0., 0.05, 0.];

    fn behind_a_wall() -> Occlusion {
        let mut o = Occlusion::default();
        o.eye = Eye { matrix: AHEAD, camera: [8.0, 8.0, 0.0], zero_to_one: true };
        o.wishes = Wishes { enabled: true, raster: true, comparing: false };
        // A whole side of a section, 10 blocks ahead.
        let wall = [5 << 8 | 3 << 12 | 15 << 15 | 15 << 19];
        o.raster([([0, 0, -1], &wall[..])].into_iter());
        o
    }

    #[test]
    fn hides_what_is_behind_the_land() {
        let o = behind_a_wall();
        let window = o.window().unwrap();
        assert!(window.hides([6.0, 6.0, -40.0, 10.0, 10.0, -36.0]));
        assert!(!window.hides([6.0, 6.0, -8.0, 10.0, 10.0, -6.0]), "in front of it");
        assert!(!window.hides([6.0, 6.0, -2.0, 10.0, 10.0, 2.0]), "too near to tell");
    }

    #[test]
    fn rests_while_nothing_moves() {
        let mut o = behind_a_wall();
        let resting: Vec<bool> = (0..9).map(|_| o.resting()).collect();
        assert_eq!(resting, [false, false, false, false, true, true, true, false, true]);
        o.eye.camera[0] += 1.0;
        assert!(!o.resting());
    }

    #[test]
    fn forgets_the_picture_when_the_camera_is_gone() {
        let mut o = behind_a_wall();
        let eye = Eye { camera: [30.0, 8.0, 0.0], ..o.eye };
        unsafe { o.begin(None, eye, o.wishes) };
        assert!(!o.has_data());
    }
}
