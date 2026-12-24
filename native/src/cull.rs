//! Hiding chunk pieces and boxes behind the depth pyramid (same maths as DepthPyramid.java), plus the
//! per-group face and view checks.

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
        // All eight corners at once; bit i of the index picks x, y or z. The sums keep DepthPyramid.java's order.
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

    /// CullParity.occludedNear: boxes the camera is close to are never hidden.
    pub fn occluded_near(&self, p: &[f64], b: [f64; 6]) -> bool {
        let cx = jclamp(p[3], b[0], b[3]) - p[3];
        let cy = jclamp(p[4], b[1], b[4]) - p[4];
        let cz = jclamp(p[5], b[2], b[5]) - p[5];
        if cx * cx + cy * cy + cz * cz < p[6] * p[6] {
            return false;
        }
        self.occluded(p[0], p[1], p[2], b)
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

fn jclamp(v: f64, lo: f64, hi: f64) -> f64 {
    let a = if v.is_nan() { v } else if v > lo { v } else { lo };
    if a.is_nan() {
        a
    } else if a < hi {
        a
    } else {
        hi
    }
}

pub fn face_mask(min_x: f64, min_y: f64, min_z: f64, cx: f64, cy: f64, cz: f64) -> i32 {
    let x = cx - min_x;
    let y = cy - min_y;
    let z = cz - min_z;
    let mut mask = 0;
    if y < 15.0 {
        mask |= 1;
    }
    if y > 1.0 {
        mask |= 2;
    }
    if z < 15.0 {
        mask |= 4;
    }
    if z > 1.0 {
        mask |= 8;
    }
    if x < 15.0 {
        mask |= 16;
    }
    if x > 1.0 {
        mask |= 32;
    }
    mask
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

/// Per chunk piece: bit 63 if hidden behind terrain, else one bit per face group (6 directions x 8
/// corners of the piece) that faces the camera and is in view.
pub fn cull_tight(
    pyr: Option<&Pyramid>,
    params: &[f64],
    sections: &[i32],
    all_boxes: &[f32],
    group_boxes: &[u8],
    frustum: &[f32],
    out: &mut [i64],
) {
    let planes = planes(frustum);
    let (cx, cy, cz) = (params[3], params[4], params[5]);
    for i in 0..out.len() {
        let ox = sections[i * 3] as f64 * 16.0;
        let oy = sections[i * 3 + 1] as f64 * 16.0;
        let oz = sections[i * 3 + 2] as f64 * 16.0;
        let a = &all_boxes[i * 6..i * 6 + 6];
        if let Some(p) = pyr {
            if a[0] <= a[3] {
                let b = [
                    ox + a[0] as f64,
                    oy + a[1] as f64,
                    oz + a[2] as f64,
                    ox + a[3] as f64,
                    oy + a[4] as f64,
                    oz + a[5] as f64,
                ];
                if p.occluded_near(params, b) {
                    out[i] = OCCLUDED as i64;
                    continue;
                }
            }
        }
        let g = &group_boxes[i * 288..i * 288 + 288];
        let mut mask = 0u64;
        // A piece fully in view (with a block to spare for parts that stick out) needs no view check per group.
        let near = [(ox - cx) as f32 - 1.0, (oy - cy) as f32 - 1.0, (oz - cz) as f32 - 1.0];
        let inside = box_inside(&planes, near, near.map(|v| v + 18.0));
        // Per octant (corner region of the piece): the union of its groups that face the camera and are in view.
        let mut oct_lo = [[f64::INFINITY; 3]; 8];
        let mut oct_hi = [[f64::NEG_INFINITY; 3]; 8];
        for group in 0..48 {
            let b = &g[group * 6..group * 6 + 6];
            if b[0] as i8 > b[3] as i8 {
                continue; // no faces in this group
            }
            let lo = [b[0] as i8 as f64, b[1] as i8 as f64, b[2] as i8 as f64];
            let hi = [b[3] as i8 as f64, b[4] as i8 as f64, b[5] as i8 as f64];
            let wlo = [ox + lo[0], oy + lo[1], oz + lo[2]];
            let whi = [ox + hi[0], oy + hi[1], oz + hi[2]];
            let dir = group >> 3;
            // A face can only be seen from the side it points to.
            let facing = match dir {
                0 => cy < whi[1],
                1 => cy > wlo[1],
                2 => cz < whi[2],
                3 => cz > wlo[2],
                4 => cx < whi[0],
                _ => cx > wlo[0],
            };
            if !facing {
                continue;
            }
            if !inside {
                let min = [(wlo[0] - cx) as f32 - 0.01, (wlo[1] - cy) as f32 - 0.01, (wlo[2] - cz) as f32 - 0.01];
                let max = [(whi[0] - cx) as f32 + 0.01, (whi[1] - cy) as f32 + 0.01, (whi[2] - cz) as f32 + 0.01];
                if !box_in_planes(&planes, min, max) {
                    continue;
                }
            }
            mask |= 1 << group;
            let o = group & 7;
            for a in 0..3 {
                oct_lo[o][a] = oct_lo[o][a].min(wlo[a]);
                oct_hi[o][a] = oct_hi[o][a].max(whi[a]);
            }
        }
        // Faces of a piece that is partly in view can still be behind a hill: one test per octant, not per group.
        if let Some(p) = pyr {
            for o in 0..8 {
                let bits = (0..6).fold(0u64, |m, d| m | 1 << (d * 8 + o));
                if mask & bits == 0 {
                    continue;
                }
                let (l, h) = (oct_lo[o], oct_hi[o]);
                if p.occluded_near(params, [l[0], l[1], l[2], h[0], h[1], h[2]]) {
                    mask &= !bits;
                }
            }
        }
        out[i] = mask as i64;
    }
}
