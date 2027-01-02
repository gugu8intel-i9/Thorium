//! Finds the sections in view, near to far, by going from one to the next through the sides that can see each other.

use crate::cull::box_in_planes;
use crate::scene::place::View;

pub const NO_NODE: i32 = -1;

/// A section as this walk needs it; kept small, because a walk reads thousands.
#[derive(Clone, Copy)]
pub struct Node {
    pub at: [i32; 3],
    pub alive: bool,
    /// A bit for each pair of sides that see each other: from * 6 + to.
    pub visibility: u64,
    /// The sections next to it, by side.
    pub near: [i32; 6],
}

/// How the walk came to a section.
#[derive(Clone, Copy, Default)]
struct Mark {
    walk: u32,
    /// The side it came in by, or 6 for the first.
    entry: u8,
    /// A bit for each direction gone on the way.
    gone: u8,
}

const FIRST: u8 = 6;

#[derive(Default)]
pub struct Walker {
    marks: Vec<Mark>,
    walk: u32,
}

/// What can be seen from where.
pub struct Look<'a> {
    pub view: &'a View,
    pub planes: [[f32; 4]; 6],
    pub cave_culling: bool,
}

impl Look<'_> {
    /// Whether any of a section can be in the picture.
    pub fn sees(&self, at: [i32; 3]) -> bool {
        let min: [f32; 3] = std::array::from_fn(|i| ((at[i] * 16) as f64 - self.view.camera[i]) as f32);
        self.view.in_reach(at) && box_in_planes(&self.planes, min, min.map(|v| v + 16.0))
    }
}

impl Walker {
    /// Puts the numbers of the sections in view into `out`.
    pub fn walk(&mut self, nodes: &[Node], start: i32, look: &Look, out: &mut Vec<i32>) {
        out.clear();
        self.marks.resize(nodes.len(), Mark::default());
        self.walk = self.walk.wrapping_add(1);
        self.marks[start as usize] = Mark { walk: self.walk, entry: FIRST, gone: 0 };
        out.push(start);
        let mut head = 0;
        while head < out.len() {
            let slot = out[head] as usize;
            head += 1;
            let (node, mark) = (&nodes[slot], self.marks[slot]);
            for (side, &next) in node.near.iter().enumerate() {
                if next == NO_NODE || self.marks[next as usize].walk == self.walk {
                    continue;
                }
                // Never back the way it came, and only through sides that can see each other.
                let back = mark.gone & 1 << (side ^ 1) != 0;
                let open = mark.entry == FIRST || node.visibility >> (mark.entry as usize * 6 + side) & 1 != 0;
                if back || (look.cave_culling && !open) || !look.sees(nodes[next as usize].at) {
                    continue;
                }
                self.marks[next as usize] = Mark { walk: self.walk, entry: side as u8 ^ 1, gone: mark.gone | 1 << side };
                out.push(next);
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::scene::built::ALL_VISIBLE;
    use crate::scene::sections::Sections;

    /// Planes that let everything through.
    const OPEN: [[f32; 4]; 6] = [[0.0, 0.0, 0.0, 1.0]; 6];

    fn walk(sections: &Sections, cave_culling: bool) -> Vec<i32> {
        let view = View::new([8.0, 8.0, 8.0], 4);
        let look = Look { view: &view, planes: OPEN, cave_culling };
        let mut out = Vec::new();
        Walker::default().walk(&sections.nodes, sections.find([0, 0, 0]).unwrap(), &look, &mut out);
        out
    }

    #[test]
    fn goes_from_near_to_far() {
        let mut s = Sections::default();
        let slots = [2, 0, 1].map(|x| s.add([x, 0, 0]));
        assert_eq!(walk(&s, true), [slots[1], slots[2], slots[0]]);
    }

    #[test]
    fn stops_at_closed_sides_unless_told_not_to() {
        let mut s = Sections::default();
        let slots = [0, 1, 2].map(|x| s.add([x, 0, 0]));
        s.nodes[slots[1] as usize].visibility = ALL_VISIBLE & !(1 << (4 * 6 + 5));
        assert_eq!(walk(&s, true), slots[..2]);
        assert_eq!(walk(&s, false), slots);
    }

    #[test]
    fn stays_within_the_distance() {
        let mut s = Sections::default();
        for x in 0..9 {
            s.add([x, 0, 0]);
        }
        assert_eq!(walk(&s, true).len(), 6);
    }
}
