//! Copies of block textures, one above the other. Each repeats by itself, which the atlas can't do, so a face as wide as
//! many blocks needs one plain lookup for each pixel.

use super::gl::*;
use super::Gpu;

pub const NO_TILE: i32 = -1;
/// What fits in the vertices.
const MOST_TILES: i64 = 4096;
const FIRST_LAYERS: usize = 256;
const MOST_BYTES: i64 = 64 << 20;
const PIXEL_BYTES: i64 = 4;

/// Minecraft's own texture with every block texture in it.
#[derive(Clone, Copy, Default)]
pub struct Atlas {
    pub texture: u32,
    pub width: i32,
    pub height: i32,
    /// How many sizes it is stored in.
    pub levels: i32,
}

/// Where each tile comes from in the atlas, from 0 to 1.
#[derive(Default)]
pub struct Places {
    pub list: Vec<[f32; 2]>,
    pub most: usize,
}

impl Places {
    /// The number of a new tile, or [`NO_TILE`] when there are too many.
    pub fn add(&mut self, place: [f32; 2]) -> i32 {
        if self.list.len() >= self.most {
            return NO_TILE;
        }
        self.list.push(place);
        self.list.len() as i32 - 1
    }
}

/// How many tiles of this size the card takes.
pub unsafe fn most(g: &Gpu, size: i32) -> usize {
    let room = MOST_BYTES / (size as i64 * size as i64 * PIXEL_BYTES);
    room.min(g.get_int(MAX_ARRAY_TEXTURE_LAYERS) as i64).min(MOST_TILES).max(0) as usize
}

#[derive(Default)]
pub struct Tiles {
    /// In pixels, each way.
    pub size: i32,
    pub texture: GLuint,
    reader: GLuint,
    layers: usize,
    filled: usize,
}

impl Tiles {
    /// Starts over with tiles of this size.
    pub fn reset(&mut self, size: i32) {
        self.size = size;
        self.layers = 0;
        self.filled = 0;
    }

    /// Copies the textures found since the last time.
    pub unsafe fn sync(&mut self, g: &Gpu, atlas: Atlas, places: &[[f32; 2]]) {
        if self.filled == places.len() {
            return;
        }
        let gl = &g.gl;
        let levels = atlas.levels.min(self.size.trailing_zeros() as i32 + 1);
        if places.len() > self.layers {
            self.create(g, levels, (places.len() * 2).clamp(FIRST_LAYERS, MOST_TILES as usize).min(most(g, self.size)));
            self.filled = 0;
        }
        let before = g.get_int(READ_FRAMEBUFFER_BINDING);
        if self.reader == 0 {
            (gl.glGenFramebuffers)(1, &mut self.reader);
        }
        (gl.glBindFramebuffer)(READ_FRAMEBUFFER, self.reader);
        (gl.glBindTexture)(TEXTURE_2D_ARRAY, self.texture);
        for level in 0..levels {
            (gl.glFramebufferTexture2D)(READ_FRAMEBUFFER, COLOR_ATTACHMENT0, TEXTURE_2D, atlas.texture, level);
            for (layer, place) in places.iter().enumerate().skip(self.filled) {
                let x = (place[0] * atlas.width as f32).round() as i32 >> level;
                let y = (place[1] * atlas.height as f32).round() as i32 >> level;
                let size = self.size >> level;
                (gl.glCopyTexSubImage3D)(TEXTURE_2D_ARRAY, level, 0, 0, layer as i32, x, y, size, size);
            }
        }
        (gl.glBindTexture)(TEXTURE_2D_ARRAY, 0);
        (gl.glBindFramebuffer)(READ_FRAMEBUFFER, before as u32);
        self.filled = places.len();
    }

    unsafe fn create(&mut self, g: &Gpu, levels: i32, room: usize) {
        let gl = &g.gl;
        if self.texture != 0 {
            (gl.glDeleteTextures)(1, &self.texture);
        }
        (gl.glGenTextures)(1, &mut self.texture);
        self.layers = room;
        (gl.glBindTexture)(TEXTURE_2D_ARRAY, self.texture);
        (gl.glTexParameteri)(TEXTURE_2D_ARRAY, TEXTURE_MAX_LEVEL, levels - 1);
        for level in 0..levels {
            let (size, layers) = (self.size >> level, self.layers as i32);
            let none = std::ptr::null();
            (gl.glTexImage3D)(TEXTURE_2D_ARRAY, level, RGBA8 as i32, size, size, layers, 0, RGBA, UNSIGNED_BYTE, none);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn says_no_when_there_is_no_room_left() {
        let mut places = Places { most: 2, ..Places::default() };
        assert_eq!([0.0; 3].map(|u| places.add([u, 0.0])), [0, 1, NO_TILE]);
    }
}
