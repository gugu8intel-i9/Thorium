//! Small CPU routines.

use std::sync::atomic::AtomicBool;

pub static MERGE_FACES: AtomicBool = AtomicBool::new(true);

// ---------------------------------------------------------------- chunk visibility graph

const INTERIOR_ROW: u32 = 0x8001;

fn vis_fill(free: &[u32; 256], region: &mut [u32; 256]) {
    let mut changed = true;
    while changed {
        changed = false;
        for pass in 0..2 {
            for k in 0..256 {
                let i = if pass == 0 { k } else { 255 - k };
                let y = i / 16;
                let z = i % 16;
                let cur = region[i];
                let mut grow = cur | cur << 1 | cur >> 1;
                if y > 0 {
                    grow |= region[i - 16];
                }
                if y < 15 {
                    grow |= region[i + 16];
                }
                if z > 0 {
                    grow |= region[i - 1];
                }
                if z < 15 {
                    grow |= region[i + 1];
                }
                let allowed = free[i] & 0xFFFF;
                grow &= allowed;
                let mut spread = grow;
                loop {
                    let prev = spread;
                    spread = (spread | spread << 1 | spread >> 1) & allowed;
                    if spread == prev {
                        break;
                    }
                }
                if spread != cur {
                    region[i] = spread;
                    changed = true;
                }
            }
        }
    }
}

fn touched_faces(region: &[u32; 256]) -> u32 {
    let mut faces = 0;
    for y in 0..16 {
        for z in 0..16 {
            let bits = region[y * 16 + z];
            if bits != 0 {
                if y == 0 {
                    faces |= 1;
                }
                if y == 15 {
                    faces |= 2;
                }
                if z == 0 {
                    faces |= 4;
                }
                if z == 15 {
                    faces |= 8;
                }
                if bits & 1 != 0 {
                    faces |= 16;
                }
                if bits & 0x8000 != 0 {
                    faces |= 32;
                }
            }
        }
    }
    faces
}

fn connect_all(faces: u32) -> u64 {
    let mut bits = 0u64;
    for a in 0..6 {
        if faces & 1 << a != 0 {
            for b in 0..6 {
                if faces & 1 << b != 0 {
                    bits |= 1u64 << (a * 6 + b);
                }
            }
        }
    }
    bits
}

pub fn visgraph(free_in: &[i32]) -> u64 {
    let mut free = [0u32; 256];
    for i in 0..256 {
        free[i] = free_in[i] as u32;
    }
    let mut visited = [0u32; 256];
    let mut region = [0u32; 256];
    let mut result = 0u64;
    for y in 0..16 {
        for z in 0..16 {
            let r = y * 16 + z;
            let border = y == 0 || y == 15 || z == 0 || z == 15;
            let mask = if border { 0xFFFF } else { INTERIOR_ROW };
            let mut candidates = free[r] & !visited[r] & mask;
            while candidates != 0 {
                let bit = candidates & candidates.wrapping_neg();
                region.fill(0);
                region[r] = bit;
                vis_fill(&free, &mut region);
                result |= connect_all(touched_faces(&region));
                for i in 0..256 {
                    visited[i] |= region[i];
                }
                candidates &= !visited[r];
            }
        }
    }
    result
}

// ---------------------------------------------------------------- greedy face merging

/// Merges one 16x16 slice. Calls `sink(u, v, w, h, cell)` per rectangle, `cell` = u + v * 16 of its first cell.
pub fn greedy_merge_with(keys: &[i64], merge: bool, mut sink: impl FnMut(i32, i32, i32, i32, usize)) {
    if !merge {
        for cell in 0..256 {
            if keys[cell] != 0 {
                sink((cell & 15) as i32, (cell >> 4) as i32, 1, 1, cell);
            }
        }
        return;
    }
    let mut rows = [0u32; 16];
    for v in 0..16 {
        let mut mask = 0u32;
        for u in 0..16 {
            if keys[u + v * 16] != 0 {
                mask |= 1 << u;
            }
        }
        rows[v] = mask;
    }
    for v in 0..16 {
        while rows[v] != 0 {
            let u0 = rows[v].trailing_zeros() as usize;
            let key = keys[u0 + v * 16];
            let mut width = 1usize;
            while u0 + width < 16 && (rows[v] >> (u0 + width)) & 1 != 0 && keys[u0 + width + v * 16] == key {
                width += 1;
            }
            let run_mask = ((1u32 << width) - 1) << u0;
            let mut height = 1usize;
            'grow: while v + height < 16 {
                if rows[v + height] & run_mask != run_mask {
                    break;
                }
                for ux in u0..u0 + width {
                    if keys[ux + (v + height) * 16] != key {
                        break 'grow;
                    }
                }
                height += 1;
            }
            for h in 0..height {
                rows[v + h] &= !run_mask;
            }
            sink(u0 as i32, v as i32, width as i32, height as i32, u0 + v * 16);
        }
    }
}

// ---------------------------------------------------------------- radix sort (far to near)

pub fn radix_sort_desc(keys: &[f32], out: &mut [i32]) {
    let n = keys.len();
    let mut index: Vec<i32> = (0..n as i32).collect();
    let mut temp = vec![0i32; n];
    let bits: Vec<u32> = keys.iter().map(|&k| !java_max0(k).to_bits()).collect();
    let mut count = [0usize; 256];
    for shift in (0..32).step_by(8) {
        count.fill(0);
        for &i in &index {
            count[(bits[i as usize] >> shift & 0xFF) as usize] += 1;
        }
        let mut sum = 0;
        for c in count.iter_mut() {
            let v = *c;
            *c = sum;
            sum += v;
        }
        for &i in &index {
            let b = (bits[i as usize] >> shift & 0xFF) as usize;
            temp[count[b]] = i;
            count[b] += 1;
        }
        std::mem::swap(&mut index, &mut temp);
    }
    out[..n].copy_from_slice(&index);
}

/// Java's Math.max(x, 0.0f): NaN stays NaN, -0.0 becomes 0.0.
fn java_max0(x: f32) -> f32 {
    if x.is_nan() {
        x
    } else if x > 0.0 {
        x
    } else {
        0.0
    }
}

// ---------------------------------------------------------------- depth pyramid

pub fn pyramid_build(data: &mut [f32], widths: &[i32], heights: &[i32], offsets: &[i32]) {
    for i in 1..widths.len() {
        let sw = widths[i - 1] as usize;
        let sh = heights[i - 1] as usize;
        let dw = widths[i] as usize;
        let dh = heights[i] as usize;
        let so = offsets[i - 1] as usize;
        let d = offsets[i] as usize;
        for y in 0..dh {
            let y0 = (y * 2).min(sh - 1);
            let y1 = (y * 2 + 1).min(sh - 1);
            for x in 0..dw {
                let x0 = (x * 2).min(sw - 1);
                let x1 = (x * 2 + 1).min(sw - 1);
                let a = jmin(data[so + y0 * sw + x0], data[so + y0 * sw + x1]);
                let b = jmin(data[so + y1 * sw + x0], data[so + y1 * sw + x1]);
                data[d + y * dw + x] = jmin(a, b);
            }
        }
    }
}

/// Java's Math.min for floats: NaN wins, -0.0 is smaller than 0.0.
pub fn jmin(a: f32, b: f32) -> f32 {
    if a.is_nan() {
        return a;
    }
    if b.is_nan() {
        return b;
    }
    if a == 0.0 && b == 0.0 {
        return if a.is_sign_negative() { a } else { b };
    }
    if a <= b {
        a
    } else {
        b
    }
}

/// Java's Math.round(float).
pub fn jround(x: f32) -> i32 {
    if x.is_nan() {
        return 0;
    }
    let f = x.floor();
    let r = if x - f >= 0.5 { f + 1.0 } else { f };
    r as i32
}

#[cfg(test)]
mod tests {
    use super::*;

    fn merged(keys: &[i64; 256], merge: bool) -> Vec<(i32, i32, i32, i32)> {
        let mut out = Vec::new();
        greedy_merge_with(keys, merge, |u, v, w, h, _| out.push((u, v, w, h)));
        out
    }

    #[test]
    fn a_whole_slice_becomes_one_face() {
        assert_eq!(merged(&[7; 256], true), [(0, 0, 16, 16)]);
        assert_eq!(merged(&[7; 256], false).len(), 256);
    }

    #[test]
    fn joins_only_equal_faces_and_covers_each_once() {
        let keys: [i64; 256] = std::array::from_fn(|i| (i as i64 * 31 / 7) % 3);
        let mut covered = [0; 256];
        for (u, v, w, h) in merged(&keys, true) {
            for cell in (v..v + h).flat_map(|y| (u..u + w).map(move |x| (x + y * 16) as usize)) {
                covered[cell] += 1;
                assert_eq!(keys[cell], keys[(u + v * 16) as usize]);
            }
        }
        assert!((0..256).all(|i| covered[i] == (keys[i] != 0) as i32));
    }

    #[test]
    fn open_space_connects_every_side_and_stone_none() {
        assert_eq!(visgraph(&[0xFFFF; 256]), (1 << 36) - 1);
        assert_eq!(visgraph(&[0; 256]), 0);
    }

    #[test]
    fn a_tunnel_connects_its_two_ends() {
        let mut rows = [0; 256];
        rows[8 * 16 + 8] = 0xFFFF;
        let between = |a: u32, b: u32| 1u64 << (a * 6 + b);
        assert_eq!(visgraph(&rows), between(4, 4) | between(4, 5) | between(5, 4) | between(5, 5));
    }

    #[test]
    fn sorts_the_largest_first_and_keeps_ties_in_order() {
        let mut order = [0; 5];
        radix_sort_desc(&[1.0, 5.5, 0.0, 5.5, 300.0], &mut order);
        assert_eq!(order, [4, 1, 3, 0, 2]);
    }

    #[test]
    fn smaller_depth_pictures_keep_the_farthest() {
        let mut data = [0.9, 0.4, 0.8, 0.7, 0.0];
        pyramid_build(&mut data, &[2, 1], &[2, 1], &[0, 4]);
        assert_eq!(data[4], 0.4);
    }
}
