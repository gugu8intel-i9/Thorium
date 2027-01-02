//! Which chunks can be built, and which still wait for their light.

use super::place::{chunk_key, chunk_of, KeyMap, KeySet};

/// Light that never comes must not leave a hole in the world.
const LONGEST_WAIT_MS: i64 = 1000;

#[derive(Default)]
pub struct Chunks {
    ready: KeySet,
    /// Since when each waits.
    unlit: KeyMap<i64>,
}

impl Chunks {
    pub fn holds(&self, x: i32, z: i32) -> bool {
        self.ready.contains(&chunk_key(x, z))
    }

    /// False when it was there already.
    pub fn add(&mut self, x: i32, z: i32) -> bool {
        self.unlit.remove(&chunk_key(x, z));
        self.ready.insert(chunk_key(x, z))
    }

    /// False when it was not there, or only waiting.
    pub fn remove(&mut self, x: i32, z: i32) -> bool {
        self.unlit.remove(&chunk_key(x, z));
        self.ready.remove(&chunk_key(x, z))
    }

    pub fn wait_for_light(&mut self, x: i32, z: i32, now: i64) {
        self.unlit.insert(chunk_key(x, z), now);
    }

    /// Whether it was waiting.
    pub fn lit(&mut self, x: i32, z: i32) -> bool {
        self.unlit.remove(&chunk_key(x, z)).is_some()
    }

    pub fn overdue(&self, now: i64) -> Vec<(i32, i32)> {
        self.unlit.iter().filter(|(_, &since)| now - since > LONGEST_WAIT_MS).map(|(&key, _)| chunk_of(key)).collect()
    }

    /// Whether the eight chunks around it are there too.
    pub fn with_neighbors(&self, x: i32, z: i32) -> bool {
        (-1..=1).all(|dx| (-1..=1).all(|dz| self.holds(x + dx, z + dz)))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn adds_each_chunk_once() {
        let mut c = Chunks::default();
        assert!(c.add(-3, 4));
        assert!(!c.add(-3, 4));
        assert!(c.holds(-3, 4));
    }

    #[test]
    fn waits_for_light_until_it_comes() {
        let mut c = Chunks::default();
        c.wait_for_light(1, 2, 0);
        assert!(!c.holds(1, 2));
        assert!(c.lit(1, 2));
        assert!(!c.lit(1, 2));
    }

    #[test]
    fn is_overdue_only_after_a_while() {
        let mut c = Chunks::default();
        c.wait_for_light(1, -2, 500);
        assert!(c.overdue(1500).is_empty());
        assert_eq!(c.overdue(1501), [(1, -2)]);
    }

    #[test]
    fn needs_all_eight_neighbours() {
        let mut c = Chunks::default();
        for i in 0..9 {
            c.add(i % 3 - 1, i / 3 - 1);
        }
        assert!(c.with_neighbors(0, 0));
        c.remove(1, 1);
        assert!(!c.with_neighbors(0, 0));
    }
}
