//! A finished mesh: a section's faces in groups, the boxes around them, and what they hide.
//!
//! Whole block faces are sorted into 48 groups, by the side they face and by eighth of the section, so that parts out
//! of view can be skipped.

use crate::mesh::Kernel;

/// The kinds of faces: 0 whole block sides, solid; 1 the same with holes; 2 other solid faces; 3 other faces with
/// holes; 4 see-through ones.
pub const KINDS: usize = 5;
pub const FREE_CUTOUT: usize = 3;
pub const TRANSLUCENT: usize = 4;
pub const GROUPS: usize = 48;
pub const GRID_INTS: usize = 4;
pub const FREE_INTS: usize = 16;
/// Set in the first word of a block face that isn't there.
pub const GRID_SKIP: u32 = 1 << 27;
/// Every pair of a section's sides can see each other.
pub const ALL_VISIBLE: u64 = (1 << 36) - 1;

const SIDES: usize = 6;
const EIGHTHS: usize = 8;
/// An empty group: its low corner is past its high one.
const NO_BOX: [i8; 6] = [17, 17, 17, 0, 0, 0];
/// For each side, the axis (0 x, 1 y, 2 z) it faces along, and those its width and height run along.
const AXIS: [usize; 6] = [1, 1, 2, 2, 0, 0];
const U_AXIS: [usize; 6] = [0, 2, 1, 0, 2, 1];
const V_AXIS: [usize; 6] = [2, 0, 0, 1, 1, 2];

pub fn is_grid(kind: usize) -> bool {
    kind < 2
}

#[derive(Debug, Default, PartialEq)]
pub struct BuiltMesh {
    /// The faces of each kind: 4 words for a whole block side, 16 for any other.
    pub faces: [Vec<u32>; KINDS],
    pub group_counts: [Vec<u16>; 2],
    /// Low and high corner of the box around each group, in blocks.
    pub group_boxes: Vec<[i8; 6]>,
    /// The box around it all.
    pub whole: [f32; 6],
    /// Solid faces merged by shape alone, the first word of each, for finding what they hide.
    pub occluders: Vec<u32>,
    /// The middle of each see-through face.
    pub centroids: Vec<f32>,
    /// Every see-through face lies in one level plane (still water): none can cover another, so their order never shows.
    pub flat_translucent: bool,
    /// Which of its sides can see each other.
    pub visibility: u64,
    /// The animated textures it may show.
    pub animated: Vec<i32>,
    /// How many faces went into the joining, and how many came out.
    pub merged: (i32, i32),
}

fn part(header: u32, axis: usize) -> u32 {
    header >> (axis * 4) & 15
}

fn side(header: u32) -> usize {
    (header >> 12 & 7) as usize
}

fn width(header: u32) -> u32 {
    (header >> 15 & 15) + 1
}

fn height(header: u32) -> u32 {
    (header >> 19 & 15) + 1
}

fn eighth(header: u32) -> usize {
    (part(header, 0) >> 3 | part(header, 1) >> 3 << 1 | part(header, 2) >> 3 << 2) as usize
}

impl BuiltMesh {
    /// Takes what the kernel made; `materials` has the number in the game for each of the kernel's own.
    pub fn of(kernel: &Kernel, materials: &[u32], visibility: u64, animated: &[i32]) -> BuiltMesh {
        let mut mesh = BuiltMesh { visibility, animated: animated.to_vec(), ..BuiltMesh::default() };
        for layer in 0..2 {
            let (faces, counts) = sorted(&kernel.grid[layer * SIDES..][..SIDES], materials);
            mesh.faces[layer] = faces;
            mesh.group_counts[layer] = counts;
        }
        for layer in 0..3 {
            mesh.faces[2 + layer] = kernel.free[layer].iter().map(|&w| w as u32).collect();
        }
        mesh.centroids = kernel.centroids.clone();
        mesh.merged = (kernel.merge_input, kernel.merge_output);
        mesh.measure();
        mesh
    }

    fn measure(&mut self) {
        self.occluders = occluders(&self.faces[0]);
        let heights = || self.faces[TRANSLUCENT].chunks_exact(4).map(|corner| corner[0] >> 16);
        self.flat_translucent = heights().all(|y| Some(y) == heights().next());
        self.group_boxes = vec![NO_BOX; GROUPS];
        self.whole = [f32::INFINITY, f32::INFINITY, f32::INFINITY, f32::NEG_INFINITY, f32::NEG_INFINITY, f32::NEG_INFINITY];
        for layer in 0..2 {
            let mut faces = self.faces[layer].chunks_exact(GRID_INTS);
            for (group, &count) in self.group_counts[layer].iter().enumerate() {
                for face in faces.by_ref().take(count as usize) {
                    let (low, high) = face_box(face[0], group / EIGHTHS);
                    for axis in 0..3 {
                        let b = &mut self.group_boxes[group];
                        b[axis] = b[axis].min(low[axis]);
                        b[axis + 3] = b[axis + 3].max(high[axis]);
                        grow(&mut self.whole, axis, low[axis] as f32);
                        grow(&mut self.whole, axis, high[axis] as f32);
                    }
                }
            }
        }
        for free in &self.faces[2..] {
            for corner in free.chunks_exact(4) {
                let at = [corner[0] & 0xFFFF, corner[0] >> 16, corner[1] & 0xFFFF];
                for (axis, packed) in at.into_iter().enumerate() {
                    grow(&mut self.whole, axis, packed as f32 / 2048.0 - 8.0);
                }
            }
        }
    }

    pub fn is_empty(&self) -> bool {
        self.faces.iter().all(|f| f.is_empty())
    }

    /// How many faces of a kind there are.
    pub fn count(&self, kind: usize) -> usize {
        self.faces[kind].len() / if is_grid(kind) { GRID_INTS } else { FREE_INTS }
    }

    /// Roughly how much memory it takes.
    pub fn bytes(&self) -> usize {
        let words: usize = self.faces.iter().map(Vec::len).sum::<usize>() + self.occluders.len() + self.centroids.len();
        words * 4 + GROUPS * (6 + 4) + std::mem::size_of::<BuiltMesh>()
    }
}

fn grow(whole: &mut [f32; 6], axis: usize, value: f32) {
    whole[axis] = whole[axis].min(value);
    whole[axis + 3] = whole[axis + 3].max(value);
}

/// The box a whole block face takes.
fn face_box(header: u32, dir: usize) -> ([i8; 3], [i8; 3]) {
    let mut low: [i8; 3] = std::array::from_fn(|axis| part(header, axis) as i8);
    let mut high = low;
    high[U_AXIS[dir]] += width(header) as i8;
    high[V_AXIS[dir]] += height(header) as i8;
    let facing = (dir & 1) as i8;
    low[AXIS[dir]] += facing;
    high[AXIS[dir]] += facing;
    (low, high)
}

/// Puts one layer's faces, a list for each side, in order of group; returns how many are in each group too.
fn sorted(sides: &[Vec<i32>], materials: &[u32]) -> (Vec<u32>, Vec<u16>) {
    let mut faces = Vec::with_capacity(sides.iter().map(Vec::len).sum());
    let mut counts = vec![0u16; GROUPS];
    for (dir, quads) in sides.iter().enumerate() {
        for e in 0..if quads.is_empty() { 0 } else { EIGHTHS } {
            for quad in quads.chunks_exact(GRID_INTS).filter(|q| eighth(q[0] as u32) == e) {
                let look = quad[1] as u32;
                let material = materials.get((look & 0xFF_FFFF) as usize).copied().unwrap_or(0);
                faces.extend_from_slice(&[quad[0] as u32, look & 0xFF00_0000 | material, quad[2] as u32, quad[3] as u32]);
                counts[dir * EIGHTHS + e] += 1;
            }
        }
    }
    (faces, counts)
}

/// The solid faces merged again by shape alone, since texture and light don't matter for what they hide.
fn occluders(grid: &[u32]) -> Vec<u32> {
    if grid.is_empty() {
        return Vec::new();
    }
    // Side, slice, v: a bit for each block along u.
    let mut rows = [0u32; SIDES * 256];
    for face in grid.chunks_exact(GRID_INTS) {
        let (h, dir) = (face[0], side(face[0]));
        if h & GRID_SKIP != 0 || dir >= SIDES {
            continue;
        }
        let run = ((1 << width(h)) - 1) << part(h, U_AXIS[dir]);
        let row = (dir * 256 + part(h, AXIS[dir]) as usize * 16) + part(h, V_AXIS[dir]) as usize;
        for bits in &mut rows[row..row + height(h) as usize] {
            *bits |= run;
        }
    }
    let mut out = Vec::new();
    for row in 0..rows.len() {
        while rows[row] != 0 {
            out.push(take_occluder(&mut rows, row));
        }
    }
    out
}

/// Takes the widest run at the start of a row, and as many rows below as have it too.
fn take_occluder(rows: &mut [u32], row: usize) -> u32 {
    let u = rows[row].trailing_zeros();
    let wide = (!(rows[row] >> u)).trailing_zeros();
    let run = ((1 << wide) - 1) << u;
    let mut high = 0;
    while row % 16 + high < 16 && rows[row + high] & run == run {
        rows[row + high] &= !run;
        high += 1;
    }
    let dir = row / 256;
    (row as u32 / 16 % 16) << (AXIS[dir] * 4)
        | u << (U_AXIS[dir] * 4)
        | (row as u32 % 16) << (V_AXIS[dir] * 4)
        | (dir as u32) << 12
        | (wide - 1) << 15
        | (high as u32 - 1) << 19
}

#[cfg(test)]
pub mod tests {
    use super::*;

    pub fn header(at: [u32; 3], dir: u32, w: u32, h: u32) -> u32 {
        at[0] | at[1] << 4 | at[2] << 8 | dir << 12 | (w - 1) << 15 | (h - 1) << 19
    }

    /// A mesh with these solid block faces.
    pub fn mesh(headers: &[u32]) -> BuiltMesh {
        let mut sides: Vec<Vec<i32>> = vec![Vec::new(); SIDES];
        for &h in headers {
            sides[side(h)].extend_from_slice(&[h as i32, 0, 0, 0]);
        }
        let (faces, counts) = sorted(&sides, &[7]);
        let mut mesh = BuiltMesh { visibility: ALL_VISIBLE, ..BuiltMesh::default() };
        mesh.faces[0] = faces;
        mesh.group_counts = [counts, vec![0; GROUPS]];
        mesh.measure();
        mesh
    }

    #[test]
    fn sorts_faces_by_side_and_eighth() {
        let (low, high) = (header([1, 2, 3], 1, 1, 1), header([9, 2, 3], 1, 1, 1));
        let m = mesh(&[high, low]);
        assert_eq!([m.faces[0][0], m.faces[0][4]], [low, high]);
        assert_eq!(m.faces[0][1], 7, "the kernel's material 0 is 7 in the game");
        assert_eq!((m.group_counts[0][8], m.group_counts[0][9]), (1, 1));
    }

    #[test]
    fn measures_the_box_of_a_face() {
        // Facing up, 4 along z and 2 along x.
        let m = mesh(&[header([1, 2, 3], 1, 4, 2)]);
        assert_eq!(m.group_boxes[8], [1, 3, 3, 3, 3, 7]);
        assert_eq!(m.whole, [1.0, 3.0, 3.0, 3.0, 3.0, 7.0]);
        assert_eq!(m.group_boxes[9], NO_BOX);
    }

    #[test]
    fn joins_what_hides_whatever_its_texture() {
        let m = mesh(&[header([0, 5, 0], 1, 16, 8), header([8, 5, 0], 1, 16, 8)]);
        assert_eq!(m.occluders, [header([0, 5, 0], 1, 16, 16)]);
    }

    #[test]
    fn knows_still_water() {
        let mut m = BuiltMesh::default();
        m.faces[TRANSLUCENT] = vec![5 << 16, 0, 0, 0, 1 | 5 << 16, 0, 0, 0];
        m.group_counts = [vec![0; GROUPS], vec![0; GROUPS]];
        m.measure();
        assert!(m.flat_translucent);
        m.faces[TRANSLUCENT][4] = 6 << 16;
        m.measure();
        assert!(!m.flat_translucent);
    }
}
