//! Draws the solid block faces near the camera into a small depth picture on the processor, to find what they hide.
//! Unlike a picture read back from the graphics card it belongs to the very frame it is used in.

/// Per direction (down, up, north, south, west, east): the axis it faces along, and those its two sides run along.
const AXIS: [usize; 6] = [1, 1, 2, 2, 0, 0];
const UAX: [usize; 6] = [0, 2, 1, 0, 2, 1];
const VAX: [usize; 6] = [2, 0, 0, 1, 1, 2];
const NEAR_W: f32 = 0.05;

pub struct Target<'a> {
    /// Bottom row first; larger is nearer, 0 is empty.
    pub depth: &'a mut [f32],
    pub width: usize,
    pub height: usize,
    pub zero_to_one: bool,
}

/// `starts` holds count + 1 offsets into `faces` (the first word of each grid quad), one range per section.
pub fn draw(t: &mut Target, m: &[f32], camera: [f64; 3], sections: &[i32], starts: &[i32], faces: &[u32]) -> i32 {
    t.depth[..t.width * t.height].fill(0.0);
    let mut drawn = 0;
    for (s, range) in starts.windows(2).enumerate() {
        let origin: [f32; 3] = std::array::from_fn(|a| (sections[s * 3 + a] as f64 * 16.0 - camera[a]) as f32);
        for &q in &faces[range[0] as usize..range[1] as usize] {
            let dir = ((q >> 12) & 7) as usize;
            if dir > 5 || (q >> 27) & 1 != 0 {
                continue;
            }
            let mut p: [f32; 3] = std::array::from_fn(|a| origin[a] + ((q >> (4 * a)) & 15) as f32);
            let axis = AXIS[dir];
            p[axis] += (dir & 1) as f32;
            // Seen from behind: nothing to draw (the plane goes through p, the camera is at 0).
            if (dir & 1 == 1) == (p[axis] >= 0.0) {
                continue;
            }
            // One corner is projected, the others are steps along the face's two sides from it.
            let w = ((q >> 15) & 15) as f32 + 1.0;
            let h = ((q >> 19) & 15) as f32 + 1.0;
            let (u, v) = (UAX[dir] * 4, VAX[dir] * 4);
            let c0: [f32; 4] = std::array::from_fn(|r| m[r] * p[0] + m[4 + r] * p[1] + m[8 + r] * p[2] + m[12 + r]);
            let c1: [f32; 4] = std::array::from_fn(|r| c0[r] + m[u + r] * w);
            let c2: [f32; 4] = std::array::from_fn(|r| c1[r] + m[v + r] * h);
            let c3: [f32; 4] = std::array::from_fn(|r| c0[r] + m[v + r] * h);
            drawn += face(t, &[c0, c1, c2, c3]) as i32;
        }
    }
    drawn
}

#[inline]
fn face(t: &mut Target, c: &[[f32; 4]; 4]) -> bool {
    // Wholly past one side of the view.
    for a in 0..2 {
        if c.iter().all(|c| c[a] > c[3]) || c.iter().all(|c| c[a] < -c[3]) {
            return false;
        }
    }
    // Cut off what is behind the camera, then to pixels: x, y, depth.
    let mut pts = [[0.0f32; 3]; 5];
    let mut n = 0;
    let (hw, hh) = (t.width as f32 * 0.5, t.height as f32 * 0.5);
    let zto = t.zero_to_one;
    let mut push = |c: [f32; 4]| {
        let i = 1.0 / c[3];
        let z = if zto { c[2] * i } else { c[2] * i * 0.5 + 0.5 };
        if n < 5 {
            pts[n] = [(c[0] * i + 1.0) * hw, (c[1] * i + 1.0) * hh, z];
            n += 1;
        }
    };
    for i in 0..4 {
        let (a, b) = (c[i], c[(i + 1) & 3]);
        if a[3] >= NEAR_W {
            push(a);
        }
        if (a[3] >= NEAR_W) != (b[3] >= NEAR_W) {
            let k = (NEAR_W - a[3]) / (b[3] - a[3]);
            let mut cut: [f32; 4] = std::array::from_fn(|j| a[j] + (b[j] - a[j]) * k);
            cut[3] = NEAR_W;
            push(cut);
        }
    }
    if n < 3 {
        return false;
    }
    let pts = &pts[..n];
    // Pixels whose middle may lie inside; small far faces often have none.
    let (mut lo, mut hi) = (pts[0], pts[0]);
    for p in &pts[1..] {
        for a in 0..3 {
            lo[a] = if p[a] < lo[a] { p[a] } else { lo[a] };
            hi[a] = if p[a] > hi[a] { p[a] } else { hi[a] };
        }
    }
    let span = |a: usize, size: usize| ((lo[a].max(0.0) + 0.5) as usize, ((hi[a].max(0.0) + 0.5) as usize).min(size));
    let (left, right) = span(0, t.width);
    let (first, last) = span(1, t.height);
    if left >= right || first >= last {
        return false;
    }
    // Depth is a flat function of the pixel position; taken from the largest triangle of the fan.
    let (mut det, mut dx, mut dy) = (0.0f32, 0.0, 0.0);
    for i in 1..n - 1 {
        let (a, b) = (pts[i], pts[i + 1]);
        let (ax, ay, az) = (a[0] - pts[0][0], a[1] - pts[0][1], a[2] - pts[0][2]);
        let (bx, by, bz) = (b[0] - pts[0][0], b[1] - pts[0][1], b[2] - pts[0][2]);
        let d = ax * by - ay * bx;
        if d.abs() > det.abs() {
            det = d;
            dx = (az * by - bz * ay) / d;
            dy = (bz * ax - az * bx) / d;
        }
    }
    if det.abs() < 0.01 {
        return false;
    }
    let far = lo[2];
    // The farthest point within the pixel, so the picture never claims more than the face hides.
    let base = pts[0][2] - (dx.abs() + dy.abs()) * 0.5;
    let mut any = false;
    for y in first..last {
        let cy = y as f32 + 0.5;
        let (mut x0, mut x1) = (f32::MAX, f32::MIN);
        for i in 0..n {
            let (a, b) = (pts[i], pts[(i + 1) % n]);
            if (a[1] <= cy) != (b[1] <= cy) {
                let x = a[0] + (b[0] - a[0]) * ((cy - a[1]) / (b[1] - a[1]));
                x0 = x0.min(x);
                x1 = x1.max(x);
            }
        }
        let from = (x0.max(0.0) + 0.5) as usize;
        let to = ((x1.max(0.0) + 0.5) as usize).min(t.width);
        if from >= to {
            continue;
        }
        any = true;
        let row = base + (cy - pts[0][1]) * dy + (0.5 - pts[0][0]) * dx;
        for (i, d) in t.depth[y * t.width + from..y * t.width + to].iter_mut().enumerate() {
            let z = row + (from + i) as f32 * dx;
            let z = if z > far { z } else { far };
            *d = if z > *d { z } else { *d };
        }
    }
    any
}

#[cfg(test)]
mod tests {
    use super::*;

    /// One wall 10 blocks ahead (-z), looked at straight on with a square 90 degree view.
    #[test]
    fn wall_ahead() {
        let m = [1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 0., -1., 0., 0., 0.05, 0.];
        let mut depth = vec![9.0; 64 * 64];
        // South face (dir 3, looking towards +z) of 16 x 16 blocks in the section from z = -16 to 0, at z = 5 (+1).
        let q = (5 << 8) | (3 << 12) | (15 << 15) | (15 << 19);
        let mut t = Target { depth: &mut depth, width: 64, height: 64, zero_to_one: true };
        assert_eq!(draw(&mut t, &m, [8.0, 8.0, 0.0], &[0, 0, -1], &[0, 1], &[q]), 1);
        // z = -10: 8 of 10 blocks to each side, so 80 % of the picture each way.
        let inside = depth.iter().filter(|&&d| d > 0.0).count();
        assert!((50 * 50..=52 * 52).contains(&inside), "{inside}");
        assert!((depth[32 * 64 + 32] - 0.005).abs() < 1e-6);
        assert_eq!(depth[0], 0.0);
        // The same face from behind.
        let mut t = Target { depth: &mut depth, width: 64, height: 64, zero_to_one: true };
        assert_eq!(draw(&mut t, &m, [8.0, 8.0, -14.0], &[0, 0, -1], &[0, 1], &[q]), 0);
    }

    /// A floor under the camera reaches behind it and must be cut, not dropped.
    #[test]
    fn floor_below() {
        let m = [1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 0., -1., 0., 0., 0.05, 0.];
        let mut depth = vec![0.0; 64 * 64];
        let q = (1 << 12) | (15 << 15) | (15 << 19);
        let mut t = Target { depth: &mut depth, width: 64, height: 64, zero_to_one: true };
        assert_eq!(draw(&mut t, &m, [8.0, 3.0, 8.0], &[0, 0, 0], &[0, 1], &[q]), 1);
        assert!(depth[5 * 64 + 32] > 0.0);
        assert!(depth[40 * 64 + 32] == 0.0);
    }
}
