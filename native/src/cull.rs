//! Hiding sections and boxes behind the depth pyramid, plus the face and view checks for each group of faces.

use crate::scene::built::BuiltMesh;

pub struct Pyramid<'a> {
    pub data: &'a [f32],
    pub widths: &'a [i32],
    pub heights: &'a [i32],
    pub offsets: &'a [i32],
    pub m: &'a [f32],
    pub zero_to_one: bool,
}

impl<'a> Pyramid<'a> {
    fn level_for(&self, px0: i32, py0: i32, px1: i32, py1: i32, max: i32) -> usize {
        let mut level = 0usize;
        while level < self.widths.len() - 1
            && ((px1 >> level) - (px0 >> level) >= max || (py1 >> level) - (py0 >> level) >= max)
        {
            level += 1;
        }
        level
    }

    fn hidden_at(&self, level: usize, px0: i32, py0: i32, px1: i32, py1: i32, nearest: f32) -> bool {
        let base = self.offsets[level] as usize;
        let lw = self.widths[level];
        let lh = self.heights[level];
        let lx1 = (px1 >> level).min(lw - 1);
        let ly1 = (py1 >> level).min(lh - 1);
        let mut y = py0 >> level;
        while y <= ly1 {
            let mut x = px0 >> level;
            while x <= lx1 {
                if self.data[base + (y * lw + x) as usize] <= nearest {
                    return false;
                }
                x += 1;
            }
            y += 1;
        }
        true
    }

    /// Box in world coordinates; origin = where the pyramid was captured.
    pub fn occluded(&self, ox: f64, oy: f64, oz: f64, b: [f64; 6]) -> bool {
        if self.widths.is_empty() {
            return false;
        }
        let m = self.m;
        let x0 = (b[0] - ox) as f32;
        let y0 = (b[1] - oy) as f32;
        let z0 = (b[2] - oz) as f32;
        let x1 = (b[3] - ox) as f32;
        let y1 = (b[4] - oy) as f32;
        let z1 = (b[5] - oz) as f32;
        // All eight corners at once; bit i of the index picks x, y or z.
        let xs = [x0, x1, x0, x1, x0, x1, x0, x1];
        let ys = [y0, y0, y1, y1, y0, y0, y1, y1];
        let zs = [z0, z0, z0, z0, z1, z1, z1, z1];
        let row = |r: usize| -> [f32; 8] { std::array::from_fn(|i| m[r] * xs[i] + m[4 + r] * ys[i] + m[8 + r] * zs[i] + m[12 + r]) };
        let w = row(3);
        if w.iter().fold(false, |near, &w| near | (w <= 0.05)) {
            return false;
        }
        let (cx, cy, cz) = (row(0), row(1), row(2));
        let nx: [f32; 8] = std::array::from_fn(|i| cx[i] / w[i]);
        let ny: [f32; 8] = std::array::from_fn(|i| cy[i] / w[i]);
        let nz: [f32; 8] = std::array::from_fn(|i| cz[i] / w[i]);
        let (min_nx, max_nx) = bounds(&nx);
        let (min_ny, max_ny) = bounds(&ny);
        // The depth range only stretches the values, so the nearest corner stays the nearest.
        let nearest = if self.zero_to_one { bounds(&nz).1 } else { bounds(&nz).1 * 0.5 + 0.5 };
        if min_nx < -1.0 || min_ny < -1.0 || max_nx > 1.0 || max_ny > 1.0 {
            return false;
        }
        let w0 = self.widths[0];
        let h0 = self.heights[0];
        // In view, so none of these is negative and dropping the fraction is the same as rounding down.
        let px0 = 0.max(((min_nx * 0.5 + 0.5) * w0 as f32) as i32 - 1);
        let py0 = 0.max(((min_ny * 0.5 + 0.5) * h0 as f32) as i32 - 1);
        let px1 = (w0 - 1).min(((max_nx * 0.5 + 0.5) * w0 as f32) as i32 + 1);
        let py1 = (h0 - 1).min(((max_ny * 0.5 + 0.5) * h0 as f32) as i32 + 1);
        let fine = self.level_for(px0, py0, px1, py1, 8);
        let coarse = self.level_for(px0, py0, px1, py1, 2);
        if self.hidden_at(coarse, px0, py0, px1, py1, nearest) {
            return true;
        }
        coarse != fine && self.hidden_at(fine, px0, py0, px1, py1, nearest)
    }
}

/// A pyramid with where it was taken from and where the camera is now.
pub struct Window<'a> {
    pub pyramid: Pyramid<'a>,
    pub origin: [f64; 3],
    pub camera: [f64; 3],
    /// Boxes nearer to the camera than this are never hidden.
    pub near: f64,
}

impl Window<'_> {
    /// Whether the land hides this box.
    pub fn hides(&self, b: [f64; 6]) -> bool {
        let away: f64 = (0..3).map(|i| (self.camera[i].max(b[i]).min(b[i + 3]) - self.camera[i]).powi(2)).sum();
        away >= self.near * self.near && self.pyramid.occluded(self.origin[0], self.origin[1], self.origin[2], b)
    }
}

/// Smallest and largest of eight numbers.
fn bounds(v: &[f32; 8]) -> (f32, f32) {
    let less = |a: f32, b: f32| if a < b { a } else { b };
    let more = |a: f32, b: f32| if a > b { a } else { b };
    let lo: [f32; 4] = std::array::from_fn(|i| less(v[i], v[i + 4]));
    let hi: [f32; 4] = std::array::from_fn(|i| more(v[i], v[i + 4]));
    (less(less(lo[0], lo[1]), less(lo[2], lo[3])), more(more(hi[0], hi[1]), more(hi[2], hi[3])))
}

/// The six view planes of a (camera-relative) view-projection matrix, column-major.
pub fn planes(m: &[f32]) -> [[f32; 4]; 6] {
    let r = |c: usize, r: usize| m[c * 4 + r];
    let mut out = [[0.0f32; 4]; 6];
    for i in 0..3 {
        for s in 0..2 {
            let sign = if s == 0 { 1.0 } else { -1.0 };
            out[i * 2 + s] = [
                r(0, 3) + sign * r(0, i),
                r(1, 3) + sign * r(1, i),
                r(2, 3) + sign * r(2, i),
                r(3, 3) + sign * r(3, i),
            ];
        }
    }
    out
}

pub fn box_in_planes(p: &[[f32; 4]; 6], min: [f32; 3], max: [f32; 3]) -> bool {
    for pl in p {
        let x = if pl[0] < 0.0 { min[0] } else { max[0] };
        let y = if pl[1] < 0.0 { min[1] } else { max[1] };
        let z = if pl[2] < 0.0 { min[2] } else { max[2] };
        if pl[0] * x + pl[1] * y + pl[2] * z < -pl[3] {
            return false;
        }
    }
    true
}

/// Whether the whole box is on the inner side of every plane.
fn box_inside(p: &[[f32; 4]; 6], min: [f32; 3], max: [f32; 3]) -> bool {
    p.iter().all(|pl| {
        let x = if pl[0] < 0.0 { max[0] } else { min[0] };
        let y = if pl[1] < 0.0 { max[1] } else { min[1] };
        let z = if pl[2] < 0.0 { max[2] } else { min[2] };
        pl[0] * x + pl[1] * y + pl[2] * z >= -pl[3]
    })
}

pub const OCCLUDED: u64 = 1 << 63;
pub const ALL_GROUPS: u64 = (1 << 48) - 1;

/// What shows of a section: bit 63 if it is hidden behind the land, else one bit per group of faces (6 sides x 8 eighths)
/// that faces the camera and is in view.
pub fn section_mask(window: Option<&Window>, planes: &[[f32; 4]; 6], camera: [f64; 3], at: [i32; 3], mesh: &BuiltMesh) -> u64 {
    let origin = at.map(|v| v as f64 * 16.0);
    let whole: [f64; 6] = std::array::from_fn(|i| origin[i % 3] + mesh.whole[i] as f64);
    if window.is_some_and(|w| w.hides(whole)) {
        return OCCLUDED;
    }
    // A section fully in view (with a block to spare for parts that stick out) needs no view check per group.
    let near: [f32; 3] = std::array::from_fn(|i| (origin[i] - camera[i]) as f32 - 1.0);
    let inside = box_inside(planes, near, near.map(|v| v + 18.0));
    let mut mask = 0u64;
    // For each eighth: the box around its groups that face the camera and are in view.
    let mut around = [[f64::INFINITY, f64::INFINITY, f64::INFINITY, f64::NEG_INFINITY, f64::NEG_INFINITY, f64::NEG_INFINITY]; 8];
    for (group, b) in mesh.group_boxes.iter().enumerate().filter(|(_, b)| b[0] <= b[3]) {
        let world: [f64; 6] = std::array::from_fn(|i| origin[i % 3] + b[i] as f64);
        // A face can only be seen from the side it points to.
        let (side, axis) = (group >> 3, [1, 1, 2, 2, 0, 0][group >> 3]);
        let facing = if side & 1 == 0 { camera[axis] < world[axis + 3] } else { camera[axis] > world[axis] };
        if !facing || !(inside || group_in_view(planes, camera, &world)) {
            continue;
        }
        mask |= 1 << group;
        let eighth = &mut around[group & 7];
        for i in 0..3 {
            eighth[i] = eighth[i].min(world[i]);
            eighth[i + 3] = eighth[i + 3].max(world[i + 3]);
        }
    }
    // Faces of a section partly in view can still be behind a hill: one test per eighth, not per group.
    if let Some(window) = window {
        for (eighth, b) in around.iter().enumerate() {
            let bits = 0x0101_0101_0101u64 << eighth;
            if mask & bits != 0 && window.hides(*b) {
                mask &= !bits;
            }
        }
    }
    mask
}

fn group_in_view(planes: &[[f32; 4]; 6], camera: [f64; 3], world: &[f64; 6]) -> bool {
    let min = std::array::from_fn(|i| (world[i] - camera[i]) as f32 - 0.01);
    let max = std::array::from_fn(|i| (world[i + 3] - camera[i]) as f32 + 0.01);
    box_in_planes(planes, min, max)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::scene::built::tests::{header, mesh};

    const OPEN: [[f32; 4]; 6] = [[0.0, 0.0, 0.0, 1.0]; 6];

    #[test]
    fn only_faces_turned_to_the_camera_show() {
        // One face up and one down, in the lowest eighth.
        let m = mesh(&[header([1, 2, 3], 0, 1, 1), header([1, 2, 3], 1, 1, 1)]);
        assert_eq!(section_mask(None, &OPEN, [8.0, 20.0, 8.0], [0; 3], &m), 1 << 8);
        assert_eq!(section_mask(None, &OPEN, [8.0, -20.0, 8.0], [0; 3], &m), 1);
    }

    #[test]
    fn groups_out_of_view_are_left_out() {
        // Only what has x above 4 (from the camera) is in view.
        let mut planes = OPEN;
        planes[0] = [1.0, 0.0, 0.0, -4.0];
        let m = mesh(&[header([1, 2, 3], 1, 1, 1), header([14, 2, 3], 1, 1, 1)]);
        assert_eq!(section_mask(None, &planes, [8.0, 20.0, 8.0], [0; 3], &m), 1 << 9);
    }
}
