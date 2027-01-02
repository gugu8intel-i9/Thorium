//! The sections of the loaded chunks, and how each is doing.

use super::built::{BuiltMesh, ALL_VISIBLE, KINDS};
use super::place::{section_key, KeyMap};
use crate::graph::{Node, NO_NODE};
use std::sync::Arc;

/// For each of a section's sides, the way to the section there.
const STEPS: [[i32; 3]; 6] = [[0, -1, 0], [0, 1, 0], [0, 0, -1], [0, 0, 1], [-1, 0, 0], [1, 0, 0]];
pub const NOWHERE: i64 = -1;

pub struct Section {
    pub at: [i32; 3],
    /// Different for every section there ever was: places in the list are used again.
    pub serial: u32,
    /// Goes up with every change to its blocks; the one that is drawn is `applied`.
    pub version: i32,
    pub applied: i32,
    pub dirty: bool,
    /// Changed by the player, who is waiting to see it.
    pub edited: bool,
    pub built: bool,
    /// Built while a chunk next to it was missing: its edge changes when that chunk arrives.
    pub early: bool,
    /// Whether what is drawn is the simpler mesh for far away, and whether it should be.
    pub far_built: bool,
    pub far_wanted: bool,
    pub built_ms: i64,
    pub in_view: bool,
    /// It has chests, signs or the like.
    pub entities: bool,
    /// None if there is nothing to draw.
    pub mesh: Option<Arc<BuiltMesh>>,
    /// Where each kind of its faces is on the card, if it is there.
    pub offsets: [i64; KINDS],
    pub on_card: bool,
    /// Where the order of its see-through faces is, and how many numbers that takes.
    pub order: Option<(i64, i64)>,
    /// Where the camera was when they were last put in order.
    pub sorted_from: Option<[f64; 3]>,
    pub fade_start: i64,
    /// The last frame it was in view.
    pub seen: u32,
    /// Which of its groups of faces can show.
    pub mask: u64,
}

impl Section {
    fn new(at: [i32; 3], serial: u32) -> Section {
        Section {
            at,
            serial,
            version: 0,
            applied: -1,
            dirty: true,
            edited: false,
            built: false,
            early: false,
            far_built: false,
            far_wanted: false,
            built_ms: 0,
            in_view: false,
            entities: false,
            mesh: None,
            offsets: [NOWHERE; KINDS],
            on_card: false,
            order: None,
            sorted_from: None,
            fade_start: 0,
            seen: 0,
            mask: 0,
        }
    }

    /// Its lowest corner, in blocks.
    pub fn origin(&self) -> [i32; 3] {
        self.at.map(|v| v * 16)
    }
}

/// Sections by number. The numbers of those that are gone are given to new ones.
#[derive(Default)]
pub struct Sections {
    pub nodes: Vec<Node>,
    list: Vec<Section>,
    by_key: KeyMap<i32>,
    free: Vec<i32>,
    serials: u32,
}

impl std::ops::Index<i32> for Sections {
    type Output = Section;

    fn index(&self, slot: i32) -> &Section {
        &self.list[slot as usize]
    }
}

impl std::ops::IndexMut<i32> for Sections {
    fn index_mut(&mut self, slot: i32) -> &mut Section {
        &mut self.list[slot as usize]
    }
}

impl Sections {
    pub fn find(&self, at: [i32; 3]) -> Option<i32> {
        self.by_key.get(&section_key(at[0], at[1], at[2])).copied()
    }

    /// Whether this number still stands for the same section.
    pub fn holds(&self, slot: i32, serial: u32) -> bool {
        self.list.get(slot as usize).is_some_and(|s| s.serial == serial) && self.nodes[slot as usize].alive
    }

    /// Adds it if it isn't there, and links it to those around it.
    pub fn add(&mut self, at: [i32; 3]) -> i32 {
        if let Some(slot) = self.find(at) {
            return slot;
        }
        self.serials += 1;
        let section = Section::new(at, self.serials);
        let node = Node { at, alive: true, visibility: ALL_VISIBLE, near: [NO_NODE; 6] };
        let slot = match self.free.pop() {
            Some(slot) => {
                self.list[slot as usize] = section;
                self.nodes[slot as usize] = node;
                slot
            }
            None => {
                self.list.push(section);
                self.nodes.push(node);
                self.list.len() as i32 - 1
            }
        };
        self.by_key.insert(section_key(at[0], at[1], at[2]), slot);
        for (side, step) in STEPS.iter().enumerate() {
            if let Some(other) = self.find([at[0] + step[0], at[1] + step[1], at[2] + step[2]]) {
                self.nodes[slot as usize].near[side] = other;
                self.nodes[other as usize].near[side ^ 1] = slot;
            }
        }
        slot
    }

    pub fn remove(&mut self, slot: i32) {
        let node = &mut self.nodes[slot as usize];
        node.alive = false;
        let (at, near) = (node.at, std::mem::replace(&mut node.near, [NO_NODE; 6]));
        for (side, &other) in near.iter().enumerate() {
            if other != NO_NODE {
                self.nodes[other as usize].near[side ^ 1] = NO_NODE;
            }
        }
        self.by_key.remove(&section_key(at[0], at[1], at[2]));
        self.list[slot as usize].mesh = None;
        self.free.push(slot);
    }

    /// The numbers of all there are.
    pub fn slots(&self) -> Vec<i32> {
        (0..self.nodes.len() as i32).filter(|&slot| self.nodes[slot as usize].alive).collect()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn links_neighbours_both_ways() {
        let mut s = Sections::default();
        let low = s.add([0, 0, 0]);
        let high = s.add([0, 1, 0]);
        assert_eq!(s.nodes[low as usize].near[1], high);
        assert_eq!(s.nodes[high as usize].near[0], low);
        s.remove(high);
        assert_eq!(s.nodes[low as usize].near[1], NO_NODE);
        assert_eq!(s.find([0, 1, 0]), None);
    }

    #[test]
    fn a_number_used_again_stands_for_another_section() {
        let mut s = Sections::default();
        let first = s.add([1, 2, 3]);
        let serial = s[first].serial;
        assert!(s.holds(first, serial));
        s.remove(first);
        assert!(!s.holds(first, serial));
        assert_eq!(s.add([4, 5, 6]), first);
        assert!(!s.holds(first, serial));
    }

    #[test]
    fn adding_twice_changes_nothing() {
        let mut s = Sections::default();
        let slot = s.add([1, 2, 3]);
        s[slot].built = true;
        assert_eq!(s.add([1, 2, 3]), slot);
        assert!(s[slot].built);
        assert_eq!(s.slots(), [slot]);
    }
}
