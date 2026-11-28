//! Chunk visibility walk (same order and result as SectionGraph.walkJava).
//!
//! Node, 48 bytes: x, y, z (i32), alive (i32), visibility (u64, 6x6 face links), neighbour slots (6 x i32, -1 none).
//! Scratch, 8 bytes per node: visited frame (i32), entry face (i8), travelled directions (u8).

use crate::cull::box_in_planes;

#[inline]
unsafe fn rd_i32(p: *const u8, off: usize) -> i32 {
    (p.add(off) as *const i32).read_unaligned()
}

#[inline]
unsafe fn rd_u64(p: *const u8, off: usize) -> u64 {
    (p.add(off) as *const u64).read_unaligned()
}

pub unsafe fn walk(
    nodes: *const u8,
    scratch: *mut u8,
    used: i32,
    planes_in: *const f32,
    start: i32,
    frame: i32,
    cam_section: *const i32,
    cam_pos: *const f64,
    render_distance: i32,
    cave_culling: bool,
    out: *mut i32,
    out_capacity: i32,
) -> i32 {
    if start < 0 || start >= used {
        return 0;
    }
    let mut planes = [[0.0f32; 4]; 6];
    for p in 0..6 {
        for c in 0..4 {
            planes[p][c] = *planes_in.add(p * 4 + c);
        }
    }
    let cam_x = *cam_section;
    let cam_z = *cam_section.add(2);
    let (px, py, pz) = (*cam_pos, *cam_pos.add(1), *cam_pos.add(2));
    let rd1 = (render_distance + 1) * (render_distance + 1);

    let visited = |slot: i32| -> *mut i32 { scratch.add(slot as usize * 8) as *mut i32 };
    let entry = |slot: i32| -> *mut i8 { scratch.add(slot as usize * 8 + 4) as *mut i8 };
    let travel = |slot: i32| -> *mut u8 { scratch.add(slot as usize * 8 + 5) };

    visited(start).write_unaligned(frame);
    *travel(start) = 0;
    *entry(start) = -1;
    let mut count = 0i32;
    *out = start;
    count += 1;
    let mut head = 0i32;
    while head < count {
        let slot = *out.add(head as usize);
        head += 1;
        let base = nodes.add(slot as usize * 48);
        let vis = rd_u64(base, 16);
        let dirs = *travel(slot);
        let ent = *entry(slot) as i32;
        for d in 0..6 {
            let next = rd_i32(base, 24 + d * 4);
            if next < 0 || next >= used || visited(next).read_unaligned() == frame {
                continue;
            }
            let opposite = d ^ 1;
            if dirs & (1 << opposite) != 0 {
                continue;
            }
            if cave_culling && ent >= 0 && (vis >> (ent as usize * 6 + d)) & 1 == 0 {
                continue;
            }
            let nb = nodes.add(next as usize * 48);
            let (sx, sy, sz) = (rd_i32(nb, 0), rd_i32(nb, 4), rd_i32(nb, 8));
            let dx = sx - cam_x;
            let dz = sz - cam_z;
            if dx * dx + dz * dz > rd1 {
                continue;
            }
            let min = [
                ((sx * 16) as f64 - px) as f32,
                ((sy * 16) as f64 - py) as f32,
                ((sz * 16) as f64 - pz) as f32,
            ];
            let max = [min[0] + 16.0, min[1] + 16.0, min[2] + 16.0];
            if !box_in_planes(&planes, min, max) {
                continue;
            }
            if count >= out_capacity {
                return count;
            }
            visited(next).write_unaligned(frame);
            *entry(next) = opposite as i8;
            *travel(next) = dirs | (1 << d);
            *out.add(count as usize) = next;
            count += 1;
        }
    }
    count
}
