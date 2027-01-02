//! Hands out pieces of a long row of units, from the smallest gap that is big enough.

use std::collections::{BTreeMap, BTreeSet};

pub struct Ranges {
    by_offset: BTreeMap<i64, i64>,
    by_size: BTreeSet<(i64, i64)>,
    capacity: i64,
    used: i64,
}

impl Ranges {
    pub fn new(capacity: i64) -> Ranges {
        let mut ranges = Ranges { by_offset: BTreeMap::new(), by_size: BTreeSet::new(), capacity, used: 0 };
        ranges.add_gap(0, capacity);
        ranges
    }

    pub fn capacity(&self) -> i64 {
        self.capacity
    }

    pub fn used(&self) -> i64 {
        self.used
    }

    /// Where there is room, or None.
    pub fn allocate(&mut self, size: i64) -> Option<i64> {
        assert!(size > 0, "size {size}");
        let &(gap, offset) = self.by_size.range((size, i64::MIN)..).next()?;
        self.remove_gap(offset, gap);
        if gap > size {
            self.add_gap(offset + size, gap - size);
        }
        self.used += size;
        Some(offset)
    }

    /// Gives a piece back, and joins it with the gaps next to it.
    pub fn free(&mut self, offset: i64, size: i64) {
        self.used -= size;
        let (mut start, mut end) = (offset, offset + size);
        if let Some((&before, &length)) = self.by_offset.range(..offset).next_back() {
            if before + length == offset {
                self.remove_gap(before, length);
                start = before;
            }
        }
        if let Some(&length) = self.by_offset.get(&end) {
            self.remove_gap(end, length);
            end += length;
        }
        self.add_gap(start, end - start);
    }

    pub fn grow(&mut self, capacity: i64) {
        let added = capacity - self.capacity;
        let old = std::mem::replace(&mut self.capacity, capacity);
        self.used += added;
        self.free(old, added);
    }

    fn add_gap(&mut self, offset: i64, size: i64) {
        self.by_offset.insert(offset, size);
        self.by_size.insert((size, offset));
    }

    fn remove_gap(&mut self, offset: i64, size: i64) {
        self.by_offset.remove(&offset);
        self.by_size.remove(&(size, offset));
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn uses_the_smallest_gap_that_fits() {
        let mut r = Ranges::new(100);
        r.allocate(50);
        r.allocate(10);
        r.allocate(20);
        r.free(0, 50);
        assert_eq!(r.allocate(15), Some(80));
    }

    #[test]
    fn says_no_when_nothing_fits() {
        let mut r = Ranges::new(100);
        assert_eq!(r.allocate(101), None);
        assert_eq!(r.used(), 0);
    }

    #[test]
    #[should_panic]
    fn refuses_an_empty_piece() {
        Ranges::new(100).allocate(0);
    }

    #[test]
    fn joins_freed_neighbours() {
        let mut r = Ranges::new(100);
        for size in [30, 30, 40] {
            r.allocate(size);
        }
        r.free(0, 30);
        r.free(60, 40);
        r.free(30, 30);
        assert_eq!(r.allocate(100), Some(0));
    }

    #[test]
    fn growing_adds_room_at_the_end() {
        let mut r = Ranges::new(100);
        r.allocate(90);
        r.grow(200);
        assert_eq!(r.allocate(110), Some(90));
        assert_eq!(r.used(), 200);
    }

    #[test]
    fn never_hands_out_the_same_place_twice() {
        let mut r = Ranges::new(100);
        let mut taken = [false; 100];
        let mut pieces = std::collections::VecDeque::new();
        let mut random = 1u32;
        for _ in 0..2000 {
            random = random.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
            let size = 1 + (random >> 16) as i64 % 12;
            let found = if (random >> 8) % 3 == 0 { None } else { r.allocate(size) };
            if let Some(offset) = found {
                for cell in &mut taken[offset as usize..(offset + size) as usize] {
                    assert!(!std::mem::replace(cell, true));
                }
                pieces.push_back((offset, size));
            } else if let Some((offset, size)) = pieces.pop_front() {
                r.free(offset, size);
                taken[offset as usize..(offset + size) as usize].fill(false);
            }
            assert_eq!(taken.iter().filter(|&&t| t).count() as i64, r.used());
        }
    }
}
