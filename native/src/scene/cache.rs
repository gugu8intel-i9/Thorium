//! Keeps finished meshes in memory, so that a place seen before needs no building.

use super::built::BuiltMesh;
use super::place::KeyMap;
use std::collections::BTreeMap;
use std::sync::Arc;

/// A mesh may take at most this part of the room.
const LARGEST_SHARE: usize = 4;
/// Near and far versions of a section have different hashes.
const FAR: u64 = 0x5_DEEC_E66D;

struct Entry {
    hash: u64,
    mesh: Arc<BuiltMesh>,
    used: u64,
}

pub struct MeshCache {
    entries: KeyMap<Entry>,
    /// Which was used when, the longest ago first.
    order: BTreeMap<u64, i64>,
    clock: u64,
    budget: usize,
    pub bytes: usize,
    pub hits: u64,
    pub misses: u64,
}

/// Sums up what a mesh is made from.
pub fn hash(ids: &[i32], light: &[u8], far: bool) -> u64 {
    let mut h = 0x9E37_79B9_7F4A_7C17u64;
    for (&id, &l) in ids.iter().zip(light) {
        h = (h ^ (id as u32 as u64 | (l as u64) << 32)).wrapping_mul(0xBF58_476D_1CE4_E5B9);
        h ^= h >> 31;
    }
    if far {
        h ^ FAR
    } else {
        h
    }
}

impl MeshCache {
    pub fn new(budget: usize) -> MeshCache {
        MeshCache { entries: KeyMap::default(), order: BTreeMap::new(), clock: 0, budget, bytes: 0, hits: 0, misses: 0 }
    }

    /// The mesh kept for this place, if it was made from the same blocks.
    pub fn get(&mut self, key: i64, hash: u64) -> Option<Arc<BuiltMesh>> {
        self.clock += 1;
        let Some(entry) = self.entries.get_mut(&key).filter(|e| e.hash == hash) else {
            self.misses += 1;
            return None;
        };
        self.hits += 1;
        self.order.remove(&entry.used);
        entry.used = self.clock;
        self.order.insert(self.clock, key);
        Some(entry.mesh.clone())
    }

    pub fn put(&mut self, key: i64, hash: u64, mesh: &Arc<BuiltMesh>) {
        if mesh.bytes() > self.budget / LARGEST_SHARE {
            return;
        }
        self.forget(key);
        self.clock += 1;
        self.bytes += mesh.bytes();
        self.entries.insert(key, Entry { hash, mesh: mesh.clone(), used: self.clock });
        self.order.insert(self.clock, key);
        while self.bytes > self.budget {
            let Some((_, &oldest)) = self.order.first_key_value() else { break };
            self.forget(oldest);
        }
    }

    fn forget(&mut self, key: i64) {
        if let Some(entry) = self.entries.remove(&key) {
            self.bytes -= entry.mesh.bytes();
            self.order.remove(&entry.used);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::scene::built::tests::{header, mesh};

    fn some(faces: u32) -> Arc<BuiltMesh> {
        Arc::new(mesh(&(0..faces).map(|i| header([i % 16, i / 16 % 16, 0], 3, 1, 1)).collect::<Vec<_>>()))
    }

    #[test]
    fn gives_back_the_same_mesh() {
        let mut cache = MeshCache::new(1 << 20);
        let m = some(3);
        cache.put(1, 42, &m);
        assert!(Arc::ptr_eq(&cache.get(1, 42).unwrap(), &m));
    }

    #[test]
    fn ignores_meshes_made_from_other_blocks() {
        let mut cache = MeshCache::new(1 << 20);
        cache.put(1, 42, &some(3));
        assert!(cache.get(1, 43).is_none());
        assert_eq!(cache.misses, 1);
    }

    #[test]
    fn drops_the_least_used_when_full() {
        let size = some(20).bytes();
        let mut cache = MeshCache::new(size * 10);
        for key in 0..100 {
            cache.put(key, 42, &some(20));
            cache.get(0, 42);
        }
        assert!(cache.get(0, 42).is_some());
        assert!(cache.get(1, 42).is_none());
        assert!(cache.bytes <= size * 10);
    }

    #[test]
    fn replacing_a_mesh_counts_it_once() {
        let mut cache = MeshCache::new(1 << 20);
        cache.put(1, 42, &some(3));
        cache.put(1, 43, &some(3));
        assert_eq!(cache.bytes, some(3).bytes());
    }

    #[test]
    fn leaves_out_meshes_that_would_fill_it() {
        let mut cache = MeshCache::new(1000);
        cache.put(1, 42, &some(100));
        assert_eq!(cache.bytes, 0);
    }

    #[test]
    fn hashes_blocks_light_and_distance() {
        let h = hash(&[1, 2], &[3, 4], false);
        assert_ne!(h, hash(&[2, 1], &[3, 4], false));
        assert_ne!(h, hash(&[1, 2], &[3, 5], false));
        assert_ne!(h, hash(&[1, 2], &[3, 4], true));
    }
}
