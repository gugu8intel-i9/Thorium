//! Chooses what to draw of the sections in view, and lists the draws for it.

use super::built::{is_grid, FREE_CUTOUT, GROUPS, KINDS, TRANSLUCENT};
use super::place::View;
use super::sections::{Section, Sections, NOWHERE};
use super::storage::{units, Storage};
use crate::cull::{ALL_GROUPS, OCCLUDED};
use std::collections::HashMap;

pub const COMMAND_INTS: usize = 5;
const INDICES_PER_QUAD: i32 = 6;
const MOST_QUADS: i64 = 65_536;
/// Units in an ordinary face.
const FREE_UNITS: i64 = 2;

/// How the draws are put together, which depends on the card and on what the tuner found.
#[derive(Clone, Copy, Default, PartialEq)]
pub struct Style {
    /// Runs of faces at most this many apart are joined; none if below 0.
    pub gap: i64,
    /// Leave out the hidden faces that fill up a page.
    pub exact: bool,
    /// Draw region by region.
    pub regions: bool,
    pub face_culling: bool,
    /// Small plants farther than this many blocks are left out; 0 for none.
    pub detail: i32,
    /// Where fog is complete: past it a pixel is exactly the sky.
    pub fog_edge: f32,
    pub fog_around: f32,
}

/// The draws of one frame: for each kind of face, which stretches of its buffer. Each takes five numbers, in the order
/// the card reads them itself where it can.
#[derive(Default)]
pub struct Plan {
    pub commands: Vec<i32>,
    /// The command each segment ends before; draws are handed over in segments, one for each region.
    pub segment_ends: Vec<i32>,
    /// First command and how many, for each kind.
    pub spans: [(i32, i32); KINDS],
    /// First segment and how many, for each kind.
    pub segments: [(i32, i32); KINDS],
    pub runs: i64,
    pub groups_skipped: i64,
    pub water_missing: i64,
    /// The sections drawn, nearest first.
    pub drawn: Vec<i32>,
    ranges: Vec<(i64, i64)>,
}

impl Plan {
    pub fn make(&mut self, sections: &Sections, storage: &Storage, visible: &[i32], view: &View, style: &Style) {
        self.commands.clear();
        self.segment_ends.clear();
        (self.runs, self.groups_skipped, self.water_missing) = (0, 0, 0);
        self.drawn.clear();
        self.drawn.extend(visible.iter().filter(|&&slot| {
            let s = &sections[slot];
            s.on_card && s.mask & OCCLUDED == 0 && !lost_in_fog(s.at, view, style)
        }));
        let drawn = std::mem::take(&mut self.drawn);
        let grouped = if style.regions { by_region(sections, &drawn) } else { Vec::new() };
        let regions = if style.regions { &grouped[..] } else { std::slice::from_ref(&drawn) };
        for kind in 0..TRANSLUCENT {
            let (start, first) = (self.count(), self.segment_ends.len() as i32);
            for region in regions {
                let before = self.count();
                for &slot in region {
                    self.add(&sections[slot], storage, kind, view, style);
                }
                self.flush(if is_grid(kind) || style.gap < 0 { style.gap } else { style.gap / 2 });
                if self.count() > before {
                    self.segment_ends.push(self.count());
                }
            }
            self.spans[kind] = (start, self.count() - start);
            self.segments[kind] = (first, self.segment_ends.len() as i32 - first);
        }
        self.add_translucent(sections, &drawn);
        self.drawn = drawn;
    }

    fn count(&self) -> i32 {
        (self.commands.len() / COMMAND_INTS) as i32
    }

    /// How many faces of a kind are drawn.
    pub fn quads(&self, kind: usize) -> i64 {
        let (start, count) = self.spans[kind];
        let own = &self.commands[start as usize * COMMAND_INTS..(start + count) as usize * COMMAND_INTS];
        own.chunks_exact(COMMAND_INTS).map(|c| (c[0] / INDICES_PER_QUAD) as i64).sum()
    }

    fn add(&mut self, section: &Section, storage: &Storage, kind: usize, view: &View, style: &Style) {
        let (offset, Some(mesh)) = (section.offsets[kind], &section.mesh) else { return };
        if offset == NOWHERE {
            return;
        }
        if is_grid(kind) {
            let full = if style.exact { 0 } else { storage.rounded(mesh, kind) };
            let mask = if style.face_culling { section.mask } else { ALL_GROUPS };
            self.add_groups(offset, full, &mesh.group_counts[kind], mask);
            return;
        }
        let farthest = (style.detail as f64 + 8.0).powi(2);
        if kind != FREE_CUTOUT || style.detail <= 0 || view.away_sq(section.at) <= farthest {
            let start = offset / FREE_UNITS;
            self.ranges.push((start, start + units(mesh, kind) / FREE_UNITS));
        }
    }

    /// Adds the groups of faces in the mask, in as few runs as that takes. `full` is the room taken, if the hidden faces
    /// at its end may be drawn too: that is worth it where it joins two draws into one.
    fn add_groups(&mut self, offset: i64, full: i64, counts: &[u16], mask: u64) {
        let mut at = offset;
        let mut run = None;
        for group in (0..GROUPS).filter(|&group| counts[group] != 0) {
            if mask >> group & 1 != 0 {
                run = run.or(Some(at));
            } else {
                self.groups_skipped += 1;
                self.ranges.extend(run.take().map(|from| (from, at)));
            }
            at += counts[group] as i64;
        }
        self.ranges.extend(run.map(|from| (from, at.max(offset + full))));
    }

    /// Turns the runs gathered so far into draws.
    fn flush(&mut self, gap: i64) {
        self.runs += self.ranges.len() as i64;
        let mut ranges = std::mem::take(&mut self.ranges);
        if gap >= 0 {
            join(&mut ranges, gap);
        }
        for (from, to) in ranges.drain(..) {
            for start in (from..to).step_by(MOST_QUADS as usize) {
                let quads = MOST_QUADS.min(to - start) as i32;
                self.commands.extend_from_slice(&[quads * INDICES_PER_QUAD, 1, 0, (start * 4) as i32, 0]);
            }
        }
        self.ranges = ranges;
    }

    /// From far to near, each section's faces in the order its index list gives.
    fn add_translucent(&mut self, sections: &Sections, drawn: &[i32]) {
        let start = self.count();
        for &slot in drawn.iter().rev() {
            let section = &sections[slot];
            if section.offsets[TRANSLUCENT] == NOWHERE {
                continue;
            }
            let Some((order, count)) = section.order else {
                self.water_missing += 1;
                continue;
            };
            let first_corner = section.offsets[TRANSLUCENT] / FREE_UNITS * 4;
            self.commands.extend_from_slice(&[count as i32, 1, order as i32, first_corner as i32, 0]);
            self.runs += 1;
        }
        self.spans[TRANSLUCENT] = (start, self.count() - start);
        self.segments[TRANSLUCENT] = (0, 0);
    }
}

/// Joins runs at most `gap` apart.
fn join(ranges: &mut Vec<(i64, i64)>, gap: i64) {
    ranges.sort_unstable();
    ranges.dedup_by(|next, last| {
        let near = next.0 <= last.1 + gap;
        if near {
            last.1 = last.1.max(next.1);
        }
        near
    });
}

fn lost_in_fog(at: [i32; 3], view: &View, style: &Style) -> bool {
    let [x, y, z] = std::array::from_fn(|i| {
        let (min, c) = ((at[i] * 16) as f64, view.camera[i]);
        (min - c).max(c - min - 16.0).max(0.0)
    });
    let flat = (x * x + z * z).sqrt();
    flat.max(y) > style.fog_edge as f64 || (flat * flat + y * y).sqrt() > style.fog_around as f64
}

/// Regions of 8 by 4 by 8 sections, in the order they are first seen.
fn by_region(sections: &Sections, drawn: &[i32]) -> Vec<Vec<i32>> {
    let mut regions: Vec<Vec<i32>> = Vec::new();
    let mut numbers = HashMap::new();
    for &slot in drawn {
        let at = sections[slot].at;
        let number = *numbers.entry([at[0] >> 3, at[1] >> 2, at[2] >> 3]).or_insert(regions.len());
        if number == regions.len() {
            regions.push(Vec::new());
        }
        regions[number].push(slot);
    }
    regions
}

#[cfg(test)]
mod tests {
    use super::*;

    fn plan(gap: i64, ranges: &[(i64, i64)]) -> Vec<(i32, i32)> {
        let mut plan = Plan { ranges: ranges.to_vec(), ..Plan::default() };
        plan.flush(gap);
        plan.commands.chunks_exact(COMMAND_INTS).map(|c| (c[3] / 4, c[0] / INDICES_PER_QUAD)).collect()
    }

    #[test]
    fn joins_runs_close_together() {
        assert_eq!(plan(5, &[(20, 30), (0, 10), (12, 15)]), [(0, 30)]);
        assert_eq!(plan(4, &[(20, 30), (0, 10), (12, 15)]), [(0, 15), (20, 10)]);
    }

    #[test]
    fn keeps_the_order_when_not_joining() {
        assert_eq!(plan(-1, &[(20, 30), (0, 10), (10, 15)]), [(20, 10), (0, 10), (10, 5)]);
    }

    #[test]
    fn splits_what_is_too_long_for_one_draw() {
        assert_eq!(plan(0, &[(5, 5 + 2 * MOST_QUADS + 7)]).len(), 3);
    }

    #[test]
    fn skips_hidden_groups() {
        let mut counts = vec![0; GROUPS];
        (counts[0], counts[3], counts[4]) = (10, 5, 7);
        let mut plan = Plan::default();
        plan.add_groups(100, 32, &counts, 1 | 1 << 4);
        assert_eq!(plan.ranges, [(100, 110), (115, 132)]);
        assert_eq!(plan.groups_skipped, 1);
        plan.ranges.clear();
        plan.add_groups(100, 0, &counts, ALL_GROUPS);
        assert_eq!(plan.ranges, [(100, 122)]);
    }

    #[test]
    fn leaves_out_what_the_fog_hides() {
        let view = View::new([8.0, 8.0, 8.0], 8);
        let style = Style { fog_edge: 40.0, fog_around: f32::MAX, ..Style::default() };
        assert!(!lost_in_fog([3, 0, 0], &view, &style));
        assert!(lost_in_fog([3, 0, 2], &view, &style));
        assert!(lost_in_fog([0, 4, 0], &view, &style));
    }

    #[test]
    fn groups_sections_by_region() {
        let mut s = Sections::default();
        let slots = [[0, 0, 0], [8, 0, 0], [7, 3, 7]].map(|at| s.add(at));
        assert_eq!(by_region(&s, &slots), [vec![slots[0], slots[2]], vec![slots[1]]]);
    }
}
