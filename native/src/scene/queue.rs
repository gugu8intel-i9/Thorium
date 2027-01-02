//! The sections that changed since they were last built, and the order to build them in.

use super::chunks::Chunks;
use super::place::{KeySet, View};
use super::sections::Sections;

const MOST_PER_FRAME: i32 = 96;
const PER_BUILDER: i32 = 24;
const REBUILD_INTERVAL_MS: i64 = 50;
const BATCH_MS: i64 = 60;
const SPREAD_MS: i64 = 400;
const URGENT_SECTIONS: i32 = 3;

pub struct Queue {
    dirty: KeySet,
    /// Those still without the chunks around them.
    waiting: KeySet,
    last: (i32, i32),
    last_batch: i64,
    edits: bool,
    builders: i32,
}

/// What to build now, most urgent first, and how many of them this frame has room for.
#[derive(Default)]
pub struct Batch {
    pub slots: Vec<i32>,
    pub limit: i32,
}

impl Queue {
    pub fn new(builders: i32) -> Queue {
        Queue {
            dirty: KeySet::default(),
            waiting: KeySet::default(),
            last: (i32::MIN, i32::MIN),
            last_batch: i64::MIN / 2,
            edits: false,
            builders,
        }
    }

    pub fn ready(&self) -> usize {
        self.dirty.len()
    }

    pub fn waiting(&self) -> usize {
        self.waiting.len()
    }

    pub fn add(&mut self, slot: i32, edited: bool) {
        self.edits |= edited;
        self.waiting.remove(&(slot as i64));
        self.dirty.insert(slot as i64);
    }

    pub fn remove(&mut self, slot: i32) {
        self.dirty.remove(&(slot as i64));
        self.waiting.remove(&(slot as i64));
    }

    /// Looking through every waiting section costs time, so this gives a batch now and then, not every frame.
    pub fn next(&mut self, land: (&Sections, &Chunks), view: &View, visible: &[i32], in_flight: i32, now: i64) -> Batch {
        self.wake(land.0, view, visible);
        let capacity = self.builders * PER_BUILDER - in_flight;
        let since = now - self.last_batch;
        let due = capacity >= self.builders * PER_BUILDER / 2 && since >= BATCH_MS;
        if !(self.edits || due) || self.dirty.is_empty() {
            return Batch::default();
        }
        self.edits = false;
        self.last_batch = now;
        let slots = self.candidates(land, view, in_flight < self.builders, now);
        let limit = limit(land.0, &slots, view, capacity, since);
        Batch { slots, limit }
    }

    fn wake(&mut self, sections: &Sections, view: &View, visible: &[i32]) {
        let here = (view.section[0], view.section[2]);
        if here != self.last {
            self.dirty.extend(self.waiting.drain());
            self.last = here;
        }
        if !self.waiting.is_empty() {
            for &slot in visible.iter().filter(|&&slot| !sections[slot].built) {
                if self.waiting.remove(&(slot as i64)) {
                    self.dirty.insert(slot as i64);
                }
            }
        }
    }

    fn candidates(&mut self, (sections, chunks): (&Sections, &Chunks), view: &View, idle: bool, now: i64) -> Vec<i32> {
        let (mut urgent, mut offscreen) = (Vec::new(), Vec::new());
        let waiting = &mut self.waiting;
        self.dirty.retain(|&key| {
            let s = &sections[key as i32];
            let around = chunks.with_neighbors(s.at[0], s.at[2]);
            let early = !s.built && s.in_view && view.inside_fog(s.at) && chunks.holds(s.at[0], s.at[2]);
            if !view.in_range(s.at) || !(around || early) {
                waiting.insert(key);
                return false;
            }
            if s.edited || !s.built || now - s.built_ms >= REBUILD_INTERVAL_MS {
                let list = if s.edited || !s.built || s.in_view { &mut urgent } else { &mut offscreen };
                list.push(key as i32);
            }
            true
        });
        let mut chosen = if urgent.is_empty() && idle { offscreen } else { urgent };
        chosen.sort_by_key(|&slot| (!sections[slot].edited, !sections[slot].in_view, view.sections_away_sq(sections[slot].at)));
        chosen
    }
}

/// A row of chunks arrives while Minecraft is busy loading it. Building it all at once too makes that frame slow, so
/// far-off pieces are spread evenly over the next frames. Big backlogs still go at full speed.
fn limit(sections: &Sections, found: &[i32], view: &View, capacity: i32, since: i64) -> i32 {
    let limit = capacity.min(MOST_PER_FRAME);
    let near = |&slot: &i32| !sections[slot].built && view.sections_away_sq(sections[slot].at) <= URGENT_SECTIONS.pow(2);
    if found.iter().any(near) {
        return limit;
    }
    limit.min(((found.len() as i64 * since.min(SPREAD_MS) / SPREAD_MS) as i32).max(2))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn land(chunks_around: i32) -> (Sections, Chunks) {
        let (mut sections, mut chunks) = (Sections::default(), Chunks::default());
        for x in -chunks_around..=chunks_around {
            for z in -chunks_around..=chunks_around {
                chunks.add(x, z);
                sections.add([x, 0, z]);
            }
        }
        (sections, chunks)
    }

    fn queue(sections: &Sections) -> Queue {
        let mut queue = Queue::new(4);
        sections.slots().iter().for_each(|&slot| queue.add(slot, false));
        queue
    }

    #[test]
    fn builds_the_nearest_first_and_leaves_the_edge_waiting() {
        let (sections, chunks) = land(2);
        let mut q = queue(&sections);
        let batch = q.next((&sections, &chunks), &View::new([8.0; 3], 8), &[], 0, 0);
        assert_eq!(batch.slots.len(), 9);
        assert_eq!(batch.slots[0], sections.find([0, 0, 0]).unwrap());
        assert_eq!(q.waiting(), 16);
    }

    #[test]
    fn edits_jump_the_queue_at_any_time() {
        let (mut sections, chunks) = land(2);
        let mut q = queue(&sections);
        let view = View::new([8.0; 3], 8);
        q.next((&sections, &chunks), &view, &[], 0, 0);
        assert!(q.next((&sections, &chunks), &view, &[], 0, 10).slots.is_empty(), "too soon after the last batch");
        let far = sections.find([1, 0, 1]).unwrap();
        sections[far].edited = true;
        q.add(far, true);
        assert_eq!(q.next((&sections, &chunks), &view, &[], 0, 10).slots[0], far);
    }

    #[test]
    fn spreads_far_sections_over_frames() {
        let (mut sections, chunks) = land(8);
        for slot in sections.slots() {
            let s = &mut sections[slot];
            s.built = s.at[0].abs() < 5 && s.at[2].abs() < 5;
            s.built_ms = i64::MIN / 2;
        }
        let mut q = queue(&sections);
        q.last_batch = 0;
        let batch = q.next((&sections, &chunks), &View::new([8.0; 3], 8), &[], 0, 100);
        assert_eq!(batch.limit, batch.slots.len() as i32 / 4);
    }

    #[test]
    fn a_section_come_into_view_no_longer_waits_for_its_neighbours() {
        let (mut sections, chunks) = land(0);
        let mut q = queue(&sections);
        let view = View::new([8.0; 3], 8);
        assert!(q.next((&sections, &chunks), &view, &[], 0, 0).slots.is_empty());
        let slot = sections.slots()[0];
        sections[slot].in_view = true;
        assert_eq!(q.next((&sections, &chunks), &view, &[slot], 0, 100).slots, [slot]);
    }
}
