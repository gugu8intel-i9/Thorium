//! Builds the clouds from larger faces than Minecraft's one for each cell of 12 by 12 blocks, and only those near the
//! view. Five bytes a face: cell / 2 (x, z), direction and flags, size in cells (x, z); read by thorium:core/clouds.

use std::f64::consts::PI;

pub const FACE_BYTES: usize = 5;
/// Fog is worked out at a face's corners, so faces stay small enough for that to be right in between.
const CAP: i32 = 8;
const WALL: i32 = 4;
const INSIDE: i32 = 16;
// Cell bits: a cloud is here, its open sides (Minecraft's order), its flat side is done.
const HERE: u8 = 1;
const OPEN_SIDES: u8 = 15;
const DONE: u8 = 32;

/// One of the four sides: its bit in a cell, its direction, and whether it runs along x.
type Wall = (u8, i32, bool);

const NORTH: Wall = (16, 2, true);
const SOUTH: Wall = (4, 3, true);
const WEST: Wall = (2, 4, false);
const EAST: Wall = (8, 5, false);

const CELL: f64 = 12.0;
const RISE: f64 = 16.0;
const TURN: f64 = 10.0 * PI / 180.0;
/// Room for view bobbing and wobble effects, which bend the picture after the camera is placed.
const SLACK: f64 = 8.0 * PI / 180.0;
/// Half a cell's diagonal, a cell of drift and the rise allowed before a rebuild.
const REACH: f64 = 9.0 + CELL * 1.5 + RISE;

/// Which cloud cells can be on screen: a cone around the view, wide enough that small turns need no new clouds.
#[derive(Clone, Copy)]
pub struct Cone {
    forward: [f64; 3],
    bottom: f64,
    half_angle: f64,
    /// None when it takes in everything.
    limits: Option<(f64, f64)>,
}

impl Cone {
    pub const ALL: Cone = Cone { forward: [0.0; 3], bottom: f64::NAN, half_angle: 0.0, limits: None };

    /// Follows the camera; true when the clouds must be built again. `bottom` is how far above the camera the clouds
    /// begin, `half_angle` from the middle of the screen to its corner.
    pub fn follow(&mut self, forward: [f64; 3], bottom: f64, half_angle: f64) -> bool {
        let turned: f64 = (0..3).map(|i| forward[i] * self.forward[i]).sum();
        let still = (bottom - self.bottom).abs() <= RISE
            && turned >= TURN.cos()
            && half_angle <= self.half_angle + PI / 180.0
            && half_angle >= self.half_angle - TURN;
        if still {
            return false;
        }
        let limit = half_angle + TURN + SLACK;
        let limits = (limit <= 85.0 * PI / 180.0).then(|| (limit.cos(), REACH / limit.sin()));
        *self = Cone { forward, bottom, half_angle, limits };
        true
    }

    /// Whether a cell of cloud could be in view.
    pub fn may_show(&self, x: i32, z: i32) -> bool {
        let Some((cos, back)) = self.limits else { return true };
        // Moving the cone's tip back by this much keeps every cell that reaches into it.
        let f = self.forward;
        let at = [x as f64 * CELL + f[0] * back, self.bottom + 2.0 + f[1] * back, z as f64 * CELL + f[2] * back];
        let ahead: f64 = (0..3).map(|i| at[i] * f[i]).sum();
        ahead > 0.0 && ahead * ahead >= at.iter().map(|v| v * v).sum::<f64>() * cos * cos
    }
}

/// Minecraft's map of the clouds, which repeats; the lowest bits of a cell are its open sides, and 0 is no cloud.
pub struct Map<'a> {
    pub cells: &'a [i64],
    pub width: i32,
    pub height: i32,
}

/// The cell the camera is in, how many cells around it to draw, and the direction and flags of the flat side it sees.
#[derive(Clone, Copy)]
pub struct Spot {
    pub x: i32,
    pub z: i32,
    pub radius: i32,
    pub face: i32,
    /// Whether clouds have a thickness, and so walls.
    pub walls: bool,
}

#[derive(Default)]
pub struct Clouds {
    cells: Vec<u8>,
    /// Every cell, nearest first.
    rings: Vec<i32>,
    radius: i32,
    size: i32,
    out: Vec<u8>,
}

impl Clouds {
    /// For views from above or below; inside the clouds the order of faces matters more, so Minecraft's way stays.
    pub fn build(&mut self, map: &Map, spot: Spot, cone: &Cone) -> &[u8] {
        if self.rings.is_empty() || self.radius != spot.radius {
            self.make_rings(spot.radius);
        }
        self.out.clear();
        self.fill(map, spot, cone);
        // The flat side facing the camera hides the rest wherever they overlap, so it goes first, in any order.
        for z in 0..self.size {
            let mut x = 0;
            while x < self.size {
                x += if self.free(x, z) { self.flat(x, z, spot.face) } else { 1 };
            }
        }
        if spot.walls {
            // Near to far, like Minecraft: a wall must be drawn before those it hides, because they are see-through.
            for i in 0..self.rings.len() {
                let at = self.rings[i];
                if self.cells[at as usize] & HERE != 0 {
                    self.walls(at);
                }
            }
        }
        &self.out
    }

    fn make_rings(&mut self, radius: i32) {
        self.radius = radius;
        self.size = 2 * radius + 1;
        let size = self.size;
        self.cells = vec![0; (size * size) as usize];
        self.rings = (0..size * size).collect();
        self.rings.sort_by_key(|at| (at % size - radius).abs() + (at / size - radius).abs());
    }

    fn fill(&mut self, map: &Map, spot: Spot, cone: &Cone) {
        let (size, radius) = (self.size, self.radius);
        for (at, out) in self.cells.iter_mut().enumerate() {
            let (x, z) = (at as i32 % size - radius, at as i32 / size - radius);
            let from = (spot.z + z).rem_euclid(map.height) * map.width + (spot.x + x).rem_euclid(map.width);
            let cell = map.cells[from as usize];
            let here = cell != 0 && x * x + z * z <= radius * radius && cone.may_show(x, z);
            *out = if here { HERE | (cell as u8 & OPEN_SIDES) << 1 } else { 0 };
        }
    }

    fn free(&self, x: i32, z: i32) -> bool {
        self.cells[(z * self.size + x) as usize] & (HERE | DONE) == HERE
    }

    /// The largest free rectangle from this cell, wide first; returns its width.
    fn flat(&mut self, x: i32, z: i32, face: i32) -> i32 {
        let most = |from: i32| CAP.min(self.size - from);
        let width = (1..most(x)).take_while(|i| self.free(x + i, z)).count() as i32 + 1;
        let row_free = |dz: &i32| (x..x + width).all(|at| self.free(at, z + dz));
        let depth = (1..most(z)).take_while(row_free).count() as i32 + 1;
        for row in z..z + depth {
            let from = (row * self.size + x) as usize;
            self.cells[from..from + width as usize].iter_mut().for_each(|cell| *cell |= DONE);
        }
        self.put([x - self.radius, z - self.radius], face, [width, depth]);
        width
    }

    fn walls(&mut self, at: i32) {
        let (x, z) = (at % self.size - self.radius, at / self.size - self.radius);
        if z != 0 {
            self.wall(at, if z > 0 { NORTH } else { SOUTH });
        }
        if x != 0 {
            self.wall(at, if x > 0 { WEST } else { EAST });
        }
        if x.abs() <= 1 && z.abs() <= 1 {
            for direction in 0..6 {
                self.put([x, z], direction | INSIDE, [1, 1]);
            }
        }
    }

    /// One wall with the open walls that continue it away from the camera, marked closed as they are used.
    fn wall(&mut self, at: i32, (open, direction, along_x): Wall) {
        if self.cells[at as usize] & open == 0 {
            return;
        }
        let (x, z) = (at % self.size - self.radius, at / self.size - self.radius);
        let along = if along_x { x } else { z };
        let step = if along < 0 { -1 } else { 1 };
        let stride = if along_x { step } else { step * self.size };
        let limit = WALL.min(self.radius - along.abs() + 1);
        let mut length = 0;
        while length < limit && self.cells[(at + length * stride) as usize] & open != 0 {
            self.cells[(at + length * stride) as usize] &= !open;
            length += 1;
        }
        let first = if step < 0 { along - length + 1 } else { along };
        if along_x {
            self.put([first, z], direction, [length, 1]);
        } else {
            self.put([x, first], direction, [1, length]);
        }
    }

    fn put(&mut self, [x, z]: [i32; 2], direction_and_flags: i32, size: [i32; 2]) {
        let flags = direction_and_flags | (x & 1) << 7 | (z & 1) << 6;
        self.out.extend_from_slice(&[(x >> 1) as u8, (z >> 1) as u8, flags as u8, size[0] as u8, size[1] as u8]);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashSet;

    /// The cells each face covers, for faces of this direction and flags.
    fn covered(faces: &[u8], direction: u8) -> Vec<(i32, i32)> {
        let own = faces.chunks_exact(FACE_BYTES).filter(|f| f[2] & 0x3F == direction);
        own.flat_map(|f| {
            let x = (f[0] as i8 as i32) * 2 + (f[2] >> 7) as i32;
            let z = (f[1] as i8 as i32) * 2 + (f[2] >> 6 & 1) as i32;
            let (w, d) = (f[3] as i32, f[4] as i32);
            (0..w * d).map(move |i| (x + i % w, z + i / w))
        })
        .collect()
    }

    fn checks() -> Vec<i64> {
        // Clouds on most cells, with every side next to a hole open.
        let here = |x: i32, z: i32| (x.rem_euclid(8) * 5 + z.rem_euclid(8) * 3) % 7 != 0;
        let sides = |x, z| [(0, -1), (1, 0), (0, 1), (-1, 0)].map(|(dx, dz)| !here(x + dx, z + dz));
        let open = |x, z| sides(x, z).iter().fold(0, |bits, &side| bits << 1 | side as i64);
        (0..64).map(|i| if here(i % 8, i / 8) { 16 | open(i % 8, i / 8) } else { 0 }).collect()
    }

    fn spot(walls: bool) -> Spot {
        Spot { x: 3, z: -2, radius: 9, face: 1, walls }
    }

    #[test]
    fn covers_every_cloud_exactly_once() {
        let cells = checks();
        let mut clouds = Clouds::default();
        let faces = clouds.build(&Map { cells: &cells, width: 8, height: 8 }, spot(false), &Cone::ALL);
        let found = covered(faces, 1);
        let unique: HashSet<_> = found.iter().copied().collect();
        assert_eq!(unique.len(), found.len());
        for (x, z) in (-9..=9).flat_map(|x| (-9..=9).map(move |z| (x, z))) {
            let cloud = cells[((z - 2i32).rem_euclid(8) * 8 + (x + 3i32).rem_euclid(8)) as usize] != 0;
            assert_eq!(unique.contains(&(x, z)), cloud && x * x + z * z <= 81, "{x} {z}");
        }
        assert!(faces.len() / FACE_BYTES < found.len() / 2, "faces are joined");
    }

    #[test]
    fn walls_stand_only_where_the_side_is_open() {
        let cells = checks();
        let mut clouds = Clouds::default();
        let faces = clouds.build(&Map { cells: &cells, width: 8, height: 8 }, spot(true), &Cone::ALL);
        let north = covered(faces, 2);
        assert!(!north.is_empty());
        for (x, z) in north {
            assert!(z > 0, "seen from the other side");
            assert_ne!(cells[((z - 2).rem_euclid(8) * 8 + (x + 3).rem_euclid(8)) as usize] & 8, 0);
        }
    }

    #[test]
    fn shows_only_what_is_ahead() {
        let mut cone = Cone::ALL;
        assert!(cone.follow([0.0, 0.0, 1.0], 100.0, 0.6));
        assert!(cone.may_show(0, 30) && !cone.may_show(0, -30));
    }

    #[test]
    fn small_turns_need_no_new_clouds() {
        let mut cone = Cone::ALL;
        cone.follow([0.0, 0.0, 1.0], 100.0, 0.6);
        assert!(!cone.follow([0.1, 0.0, 0.995], 105.0, 0.6));
        assert!(cone.follow([0.5, 0.0, 0.866], 100.0, 0.6), "turned away");
        assert!(cone.follow([0.5, 0.0, 0.866], 130.0, 0.6), "rose");
    }
}
