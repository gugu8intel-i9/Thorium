//! A buffer on the graphics card handed out in pieces; grows when it is full.

use super::ranges::Ranges;
use crate::gpu::{gl, Gpu};
use std::ffi::c_void;

const LEAST_TEXELS: i64 = 65_536;
const TEXEL_BYTES: i64 = 16;
/// It starts growing ahead of need when less than 3/20 are free.
const FULL_SHARE: f64 = 0.85;
/// Growing by less than this isn't worth the copying.
const LEAST_GROWTH: f64 = 1.05;

pub struct Arena {
    name: &'static str,
    unit_bytes: i64,
    ranges: Ranges,
    handle: i32,
    /// How much of it the driver lets a shader read.
    driver_limit: i64,
    /// Written at the start of every unit that is not in use.
    clear: Option<i32>,
    limit_warned: bool,
    /// Size of the bigger buffer it is moving to a piece at a time, or 0.
    growing_to: i64,
}

impl Arena {
    /// `format` is 0 when no shader reads it as a texture.
    pub unsafe fn new(g: &mut Gpu, name: &'static str, unit_bytes: i64, units: i64, format: u32) -> Arena {
        let driver_limit = if format == 0 {
            i64::MAX
        } else {
            (g.get_int(gl::MAX_TEXTURE_BUFFER_SIZE) as u32 as i64).max(LEAST_TEXELS) * TEXEL_BYTES / unit_bytes
        };
        let handle = g.arena_create(units * unit_bytes, format);
        let ranges = Ranges::new(units);
        Arena { name, unit_bytes, ranges, handle, driver_limit, clear: None, limit_warned: false, growing_to: 0 }
    }

    pub unsafe fn keep_cleared(mut self, g: &mut Gpu, word: u32) -> Arena {
        self.clear = Some(word as i32);
        self.fill(g, 0, self.ranges.capacity());
        self
    }

    unsafe fn fill(&self, g: &mut Gpu, from: i64, units: i64) {
        if let Some(word) = self.clear.filter(|_| units > 0) {
            g.arena_fill(self.handle, from, units, self.unit_bytes as i32, word);
        }
    }

    pub fn buffer(&self, g: &Gpu) -> u32 {
        g.arena(self.handle).map_or(0, |a| a.buffer)
    }

    pub fn texture(&self, g: &Gpu) -> u32 {
        g.arena(self.handle).map_or(0, |a| a.texture)
    }

    pub fn used_bytes(&self) -> i64 {
        self.ranges.used() * self.unit_bytes
    }

    pub fn capacity(&self) -> i64 {
        self.ranges.capacity()
    }

    /// The size it has, or the one it is growing to.
    pub fn planned_bytes(&self) -> i64 {
        self.ranges.capacity().max(self.growing_to) * self.unit_bytes
    }

    /// Where there is room, growing up to `most_bytes` for it.
    pub unsafe fn allocate(&mut self, g: &mut Gpu, units: i64, most_bytes: i64) -> Option<i64> {
        loop {
            if let Some(offset) = self.ranges.allocate(units) {
                return Some(offset);
            }
            let current = self.ranges.capacity();
            let limit = self.driver_limit.min(most_bytes / self.unit_bytes);
            if current >= limit {
                if current >= self.driver_limit && !std::mem::replace(&mut self.limit_warned, true) {
                    let megabytes = (current * self.unit_bytes) >> 20;
                    g.note(format!("{} is full at the driver's limit ({megabytes} MB); lower the render distance", self.name));
                }
                return None;
            }
            self.grow(g, limit.min((current + current / 4).max(current + units)));
        }
    }

    pub unsafe fn free(&mut self, g: &mut Gpu, offset: i64, units: i64) {
        self.ranges.free(offset, units);
        self.fill(g, offset, units);
    }

    pub unsafe fn ensure(&mut self, g: &mut Gpu, units: i64) {
        if units > self.ranges.capacity() {
            self.grow(g, units.max(self.ranges.capacity() * 2));
        }
    }

    unsafe fn grow(&mut self, g: &mut Gpu, at_least: i64) {
        let old = self.ranges.capacity();
        let new = at_least.max(std::mem::take(&mut self.growing_to));
        g.arena_grow(self.handle, old * self.unit_bytes, new * self.unit_bytes);
        self.ranges.grow(new);
        self.fill(g, old, new - old);
        g.note(format!("{} grew to {} MB", self.name, (new * self.unit_bytes) >> 20));
    }

    /// Moves on to a bigger buffer without one long pause: grows ahead of need, copying at most `step_bytes` a frame.
    pub unsafe fn grow_ahead(&mut self, g: &mut Gpu, limit_bytes: i64, step_bytes: i64) {
        let current = self.ranges.capacity();
        if self.growing_to > 0 {
            if g.arena_grow_step(self.handle, step_bytes) {
                self.ranges.grow(std::mem::take(&mut self.growing_to));
            }
        } else if self.ranges.used() as f64 > current as f64 * FULL_SHARE {
            let target = (current + current / 4).min(limit_bytes / self.unit_bytes);
            if target as f64 > current as f64 * LEAST_GROWTH {
                g.arena_grow_begin(self.handle, target * self.unit_bytes);
                self.growing_to = target;
            }
        }
    }

    pub unsafe fn upload<T>(&self, g: &mut Gpu, offset: i64, data: &[T]) {
        let bytes = std::mem::size_of_val(data) as i64;
        g.arena_upload(self.handle, offset * self.unit_bytes, data.as_ptr() as *const c_void, bytes);
    }
}
