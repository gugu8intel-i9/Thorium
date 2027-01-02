//! Where sections are, and where the player looks from.

use std::collections::{HashMap, HashSet};
use std::hash::{BuildHasherDefault, Hasher};

/// Sections and chunks are looked up thousands of times a frame; one multiplication spreads their keys well enough.
#[derive(Default)]
pub struct KeyHasher(u64);

impl Hasher for KeyHasher {
    fn finish(&self) -> u64 {
        self.0
    }

    fn write(&mut self, bytes: &[u8]) {
        for &b in bytes {
            self.write_u64(b as u64);
        }
    }

    fn write_u64(&mut self, v: u64) {
        let h = (self.0 ^ v).wrapping_mul(0x9E37_79B9_7F4A_7C15);
        self.0 = h ^ h >> 32;
    }

    fn write_i64(&mut self, v: i64) {
        self.write_u64(v as u64);
    }
}

pub type KeyMap<V> = HashMap<i64, V, BuildHasherDefault<KeyHasher>>;
pub type KeySet = HashSet<i64, BuildHasherDefault<KeyHasher>>;

/// A section's place as one number, the way Minecraft's SectionPos packs it.
pub fn section_key(x: i32, y: i32, z: i32) -> i64 {
    (x as i64 & 0x3F_FFFF) << 42 | (z as i64 & 0x3F_FFFF) << 20 | (y as i64 & 0xF_FFFF)
}

pub fn chunk_key(x: i32, z: i32) -> i64 {
    x as u32 as i64 | (z as i64) << 32
}

pub fn chunk_of(key: i64) -> (i32, i32) {
    (key as i32, (key >> 32) as i32)
}

pub fn distance_sq(a: [f64; 3], b: [f64; 3]) -> f64 {
    (0..3).map(|i| (a[i] - b[i]) * (a[i] - b[i])).sum()
}

/// Where the player looks from, the section that is in, and how many chunks away they see.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct View {
    pub camera: [f64; 3],
    pub section: [i32; 3],
    pub distance: i32,
}

impl View {
    pub fn new(camera: [f64; 3], distance: i32) -> View {
        View { camera, section: camera.map(|c| (c.floor() as i32) >> 4), distance }
    }

    /// In whole sections.
    pub fn sections_away_sq(&self, at: [i32; 3]) -> i32 {
        (0..3).map(|i| (at[i] - self.section[i]).pow(2)).sum()
    }

    /// One more than the view, because that ring has to be loaded for the last visible one to be built.
    pub fn in_range(&self, at: [i32; 3]) -> bool {
        (at[0] - self.section[0]).abs() <= self.distance + 1 && (at[2] - self.section[2]).abs() <= self.distance + 1
    }

    /// Whether the walk from section to section may go this far.
    pub fn in_reach(&self, at: [i32; 3]) -> bool {
        let (dx, dz) = (at[0] - self.section[0], at[2] - self.section[2]);
        dx * dx + dz * dz <= (self.distance + 1).pow(2)
    }

    /// Whether any of it is near enough to show through the fog at the edge of the view.
    pub fn inside_fog(&self, at: [i32; 3]) -> bool {
        let beyond = |i: usize| ((at[i] * 16) as f64 + 8.0 - self.camera[i]).abs() - 8.0;
        let (dx, dz) = (beyond(0).max(0.0), beyond(2).max(0.0));
        let end = self.distance as f64 * 16.0;
        dx * dx + dz * dz < end * end
    }

    /// From the camera to the middle of a section, squared, in blocks.
    pub fn away_sq(&self, at: [i32; 3]) -> f64 {
        distance_sq(middle(at), self.camera)
    }
}

/// The middle of a section, in blocks.
pub fn middle(at: [i32; 3]) -> [f64; 3] {
    at.map(|v| (v * 16) as f64 + 8.0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn keys_keep_places_apart() {
        let mut seen = HashSet::new();
        for x in [-30_000, -1, 0, 7] {
            for y in [-4, 0, 19] {
                for z in [-30_000, -1, 0, 7] {
                    assert!(seen.insert(section_key(x, y, z)));
                }
            }
        }
        assert_eq!(chunk_of(chunk_key(-3, 4)), (-3, 4));
        assert_eq!(chunk_of(chunk_key(5, -6)), (5, -6));
    }

    #[test]
    fn a_view_knows_its_section() {
        let view = View::new([-0.5, 64.0, 31.9], 8);
        assert_eq!(view.section, [-1, 4, 1]);
        assert_eq!(view.sections_away_sq([1, 4, 1]), 4);
        assert!(view.in_range([8, 0, 1]) && !view.in_range([9, 0, 1]));
    }

    #[test]
    fn fog_ends_at_the_nearest_edge() {
        let view = View::new([8.0, 64.0, 8.0], 2);
        assert!(view.inside_fog([2, 0, 0]));
        assert!(!view.inside_fog([3, 0, 0]));
    }
}
