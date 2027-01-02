//! What the builder threads share: the jobs given out, the meshes kept for reuse, and the finished work.

use super::built::{BuiltMesh, TRANSLUCENT};
use super::cache::{self, MeshCache};
use super::place::{section_key, KeyMap};
use crate::gpu::tiles::{Places, NO_TILE};
use crate::kernels;
use crate::mesh::{Inputs, Kernel};
use std::cell::RefCell;
use std::collections::{HashMap, VecDeque};
use std::sync::{Arc, Mutex, MutexGuard, PoisonError};
use std::time::Instant;

/// A section to build, as it was when the builder was sent off.
#[derive(Clone)]
pub struct Job {
    pub slot: i32,
    pub serial: u32,
    pub version: i32,
    pub at: [i32; 3],
    pub far: bool,
    /// Changed by the player, who is waiting to see it.
    pub edited: bool,
    /// It has chests, signs or the like.
    pub entities: bool,
    pub camera: [f64; 3],
}

pub struct Finished {
    pub number: i32,
    pub job: Job,
    pub mesh: Arc<BuiltMesh>,
    /// The see-through faces, farthest first.
    pub order: Vec<i32>,
}

/// Totals since the world was opened.
#[derive(Clone, Copy, Default)]
pub struct Totals {
    pub built: i64,
    pub early: i64,
    pub nanos: i64,
    pub faces: i64,
    pub merged: (i64, i64),
}

/// Numbers every pair of a texture and a colour that the land is drawn with.
#[derive(Default)]
pub struct Materials {
    numbers: KeyMap<u32>,
    /// Red, green, blue and the tile of each, as the shaders read them.
    pub entries: Vec<[f32; 4]>,
    /// The tile of each texture.
    tiles: Vec<i32>,
}

impl Materials {
    /// What fits beside the shading in a face's second word.
    const MOST: usize = 1 << 24;

    pub fn set_tile(&mut self, sprite: usize, tile: i32) {
        if self.tiles.len() <= sprite {
            self.tiles.resize(sprite + 1, NO_TILE);
        }
        self.tiles[sprite] = tile;
    }

    fn number(&mut self, sprite: i32, rgb: i32) -> u32 {
        let key = (sprite as i64) << 24 | rgb as i64;
        if let Some(&number) = self.numbers.get(&key) {
            return number;
        }
        if self.entries.len() >= Self::MOST {
            return 0;
        }
        let number = self.entries.len() as u32;
        let part = |shift: i32| (rgb >> shift & 0xFF) as f32 / 255.0;
        let tile = self.tiles.get(sprite as usize).copied().unwrap_or(NO_TILE).max(0);
        self.entries.push([part(16), part(8), part(0), tile as f32]);
        self.numbers.insert(key, number);
        number
    }
}

pub struct Workshop {
    jobs: HashMap<i32, Job>,
    last_job: i32,
    cache: MeshCache,
    pub materials: Materials,
    pub tiles: Places,
    edited: VecDeque<Finished>,
    others: VecDeque<Finished>,
    pub totals: Totals,
}

static WORKSHOP: Mutex<Option<Workshop>> = Mutex::new(None);

/// One builder that failed must not stop the others.
pub fn lock() -> MutexGuard<'static, Option<Workshop>> {
    WORKSHOP.lock().unwrap_or_else(PoisonError::into_inner)
}

impl Workshop {
    pub fn new(cache_bytes: usize, most_tiles: usize, last_job: i32) -> Workshop {
        Workshop {
            jobs: HashMap::new(),
            last_job,
            cache: MeshCache::new(cache_bytes),
            materials: Materials::default(),
            tiles: Places { list: Vec::new(), most: most_tiles },
            edited: VecDeque::new(),
            others: VecDeque::new(),
            totals: Totals::default(),
        }
    }

    /// Starts over; numbers of old jobs are never used again, so what they bring is ignored.
    pub fn open(cache_bytes: usize, most_tiles: usize) {
        let mut shop = lock();
        let last = shop.as_ref().map_or(0, |w| w.last_job);
        *shop = Some(Workshop::new(cache_bytes, most_tiles, last));
    }

    pub fn give_out(&mut self, job: Job) -> i32 {
        self.last_job += 1;
        self.jobs.insert(self.last_job, job);
        self.last_job
    }

    /// Given out and not yet taken back.
    pub fn in_flight(&self) -> usize {
        self.jobs.len() + self.edited.len() + self.others.len()
    }

    /// What the player changed always shows at once; the rest of a burst is spread over the next frames.
    pub fn take_back(&mut self, in_time: bool) -> Option<Finished> {
        self.edited.pop_front().or_else(|| if in_time { self.others.pop_front() } else { None })
    }

    /// Bytes kept for reuse, how often that helped, and how often not.
    pub fn cache_use(&self) -> [i64; 3] {
        [self.cache.bytes as i64, self.cache.hits as i64, self.cache.misses as i64]
    }

    fn finish(&mut self, number: i32, mesh: Arc<BuiltMesh>, order: Vec<i32>, nanos: i64) {
        let Some(job) = self.jobs.remove(&number) else { return };
        let t = &mut self.totals;
        t.built += 1;
        t.nanos += nanos;
        t.faces += (0..mesh.faces.len()).map(|kind| mesh.count(kind) as i64).sum::<i64>();
        t.merged.0 += mesh.merged.0 as i64;
        t.merged.1 += mesh.merged.1 as i64;
        let queue = if job.edited { &mut self.edited } else { &mut self.others };
        queue.push_back(Finished { number, job, mesh, order });
    }
}

/// One builder thread's own room to work in.
struct Bench {
    kernel: Kernel,
    started: Instant,
    hash: u64,
}

thread_local! {
    static BENCH: RefCell<Bench> = RefCell::new(Bench { kernel: Kernel::new(), started: Instant::now(), hash: 0 });
}

/// The builder is about to read a section's blocks.
pub fn begin() {
    BENCH.with(|b| b.borrow_mut().started = Instant::now());
}

/// Finishes the job with a mesh made before from the same blocks, if there is one, and returns 0; also if nobody waits
/// for the job any more. Otherwise 1 if a whole mesh is needed, 2 for the simpler one for far away.
pub fn reuse(number: i32, ids: &[i32], light: &[u8]) -> i32 {
    let Some(job) = lock().as_ref().and_then(|w| w.jobs.get(&number).cloned()) else { return 0 };
    let hash = cache::hash(ids, light, job.far);
    let found = lock().as_mut().and_then(|w| w.cache.get(section_key(job.at[0], job.at[1], job.at[2]), hash));
    let started = BENCH.with(|b| {
        let mut bench = b.borrow_mut();
        bench.hash = hash;
        bench.started
    });
    let Some(mesh) = found else { return 1 + job.far as i32 };
    hand_in(number, &job, mesh, started);
    0
}

/// Builds the job's mesh. `free` has a bit for each block that can be seen through, by rows.
pub fn build(number: i32, free: &[i32], animated: &[i32], input: Option<&Inputs>) {
    let Some(job) = lock().as_ref().and_then(|w| w.jobs.get(&number).cloned()) else { return };
    let visibility = kernels::visgraph(free);
    BENCH.with(|b| {
        let bench = &mut *b.borrow_mut();
        let mesh = match input {
            None => BuiltMesh { visibility, ..BuiltMesh::default() },
            Some(input) => {
                bench.kernel.run(input, job.far);
                let numbers = number_materials(bench.kernel.palette());
                BuiltMesh::of(&bench.kernel, &numbers, visibility, animated)
            }
        };
        let mesh = Arc::new(mesh);
        if let Some(shop) = lock().as_mut().filter(|w| w.jobs.contains_key(&number)) {
            shop.cache.put(section_key(job.at[0], job.at[1], job.at[2]), bench.hash, &mesh);
        }
        hand_in(number, &job, mesh, bench.started);
    });
}

/// The number in the game of each material the kernel met.
fn number_materials(palette: &[i32]) -> Vec<u32> {
    let mut shop = lock();
    let Some(shop) = shop.as_mut() else { return Vec::new() };
    palette.chunks_exact(2).map(|pair| shop.materials.number(pair[0], pair[1])).collect()
}

/// A hole in the world is better than a crash.
pub fn fail(number: i32) {
    if let Some(shop) = lock().as_mut() {
        let empty = BuiltMesh { visibility: super::built::ALL_VISIBLE, ..BuiltMesh::default() };
        shop.finish(number, Arc::new(empty), Vec::new(), 0);
    }
}

fn hand_in(number: i32, job: &Job, mesh: Arc<BuiltMesh>, started: Instant) {
    let order = far_to_near(&mesh, job.at, job.camera);
    if let Some(shop) = lock().as_mut() {
        shop.finish(number, mesh, order, started.elapsed().as_nanos() as i64);
    }
}

/// The order to draw a mesh's see-through faces in, seen from the camera.
pub fn far_to_near(mesh: &BuiltMesh, at: [i32; 3], camera: [f64; 3]) -> Vec<i32> {
    let count = mesh.count(TRANSLUCENT);
    let from: [f32; 3] = std::array::from_fn(|i| (camera[i] - (at[i] * 16) as f64) as f32);
    let distances: Vec<f32> =
        mesh.centroids.chunks_exact(3).take(count).map(|c| (0..3).map(|i| (c[i] - from[i]) * (c[i] - from[i])).sum()).collect();
    let mut order = vec![0; distances.len()];
    kernels::radix_sort_desc(&distances, &mut order);
    order
}

#[cfg(test)]
mod tests {
    use super::*;

    fn job(edited: bool) -> Job {
        Job { slot: 1, serial: 1, version: 0, at: [0; 3], far: false, edited, entities: false, camera: [0.0; 3] }
    }

    fn mesh() -> Arc<BuiltMesh> {
        Arc::new(BuiltMesh::default())
    }

    #[test]
    fn what_the_player_changed_comes_first_and_always() {
        let mut shop = Workshop::new(0, 0, 0);
        let (other, edited) = (shop.give_out(job(false)), shop.give_out(job(true)));
        shop.finish(other, mesh(), Vec::new(), 0);
        shop.finish(edited, mesh(), Vec::new(), 0);
        assert_eq!(shop.take_back(false).unwrap().number, edited);
        assert!(shop.take_back(false).is_none());
        assert_eq!(shop.in_flight(), 1);
        assert_eq!(shop.take_back(true).unwrap().number, other);
        assert_eq!(shop.in_flight(), 0);
    }

    #[test]
    fn ignores_jobs_of_the_world_before() {
        let mut shop = Workshop::new(0, 0, 7);
        shop.finish(5, mesh(), Vec::new(), 0);
        assert_eq!(shop.in_flight(), 0);
        assert_eq!(shop.give_out(job(false)), 8);
    }

    #[test]
    fn numbers_each_material_once() {
        let mut m = Materials::default();
        m.set_tile(3, 12);
        assert_eq!(m.number(3, 0xFF0000), 0);
        assert_eq!(m.number(4, 0xFF0000), 1);
        assert_eq!(m.number(3, 0xFF0000), 0);
        assert_eq!(m.entries, [[1.0, 0.0, 0.0, 12.0], [1.0, 0.0, 0.0, 0.0]]);
    }

    #[test]
    fn puts_the_farthest_face_first() {
        let mut m = BuiltMesh::default();
        m.faces[TRANSLUCENT] = vec![0; 3 * 16];
        m.centroids = vec![1.0, 0.0, 0.0, 9.0, 0.0, 0.0, 4.0, 0.0, 0.0];
        assert_eq!(far_to_near(&m, [0; 3], [0.0; 3]), [1, 2, 0]);
        assert_eq!(far_to_near(&m, [0; 3], [10.0, 0.0, 0.0]), [0, 2, 1]);
    }
}
