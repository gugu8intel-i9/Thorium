//! The land of the world being played. Minecraft's render thread calls in every frame: first to take in what changed and
//! was built, then to find out what shows, then to draw it.

use super::built::{KINDS, TRANSLUCENT};
use super::chunks::Chunks;
use super::occlusion::Occlusion;
use super::place::View;
use super::plan::{Plan, Style};
use super::queue::{Batch, Queue};
use super::sections::Sections;
use super::storage::{needs_sort, Storage};
use super::workshop::{self, far_to_near, Finished, Job, Workshop};
use crate::cull::{planes, section_mask, ALL_GROUPS};
use crate::gpu::kept::{Kept, Moment};
use crate::gpu::terrain::{self, KindDraws, Pass};
use crate::gpu::tiles::{self, Atlas, Tiles};
use crate::gpu::Gpu;
use crate::graph::{Look, Walker};
use std::time::{Duration, Instant};

/// Long enough ago that a section drawn again doesn't fade in again.
const FADED_MS: i64 = 100_000;
const SORTS_PER_FRAME: usize = 8;
/// Blocks of slack for the simpler mesh, so that walking back and forth doesn't flicker.
const FAR_SLACK: f64 = 8.0;
const FAR_STEP: f64 = 8.0;
pub const STATS: usize = 32;

/// What a frame looks like from outside: the camera, and the player's settings.
#[derive(Clone, Copy)]
pub struct Frame {
    pub view: View,
    /// Minecraft's clock, in milliseconds.
    pub now: i64,
    pub matrix: [f32; 16],
    pub cave_culling: bool,
    /// Farther than this, in blocks, sections get the simpler mesh; 0 for never.
    pub far: i32,
    /// Leave out what is hidden behind the land.
    pub occlusion: bool,
    /// How long each kind of chunk work may take.
    pub budget: Duration,
    pub style: Style,
}

/// Which faces the camera sees differently from now on.
#[derive(Default)]
struct FarDetail {
    cell: [i64; 3],
    distance: i32,
}

/// One world.
struct World {
    sections: Sections,
    chunks: Chunks,
    queue: Queue,
    far: FarDetail,
    /// The lowest and highest section of a chunk.
    heights: (i32, i32),
}

pub struct Land {
    plain: bool,
    storage: Storage,
    tiles: Tiles,
    kept: Kept,
    world: World,
    walker: Walker,
    pub visible: Vec<i32>,
    plan: Plan,
    frame: Option<Frame>,
    /// The last time each animated texture was in view, by its number.
    sprites: Vec<u32>,
    sprite_frame: u32,
}

/// How a world is opened.
pub struct Opening {
    pub heights: (i32, i32),
    pub builders: i32,
    pub cache_bytes: usize,
    pub tile_size: i32,
}

impl World {
    fn new(opening: &Opening) -> World {
        World {
            sections: Sections::default(),
            chunks: Chunks::default(),
            queue: Queue::new(opening.builders),
            far: FarDetail { cell: [i64::MIN; 3], distance: -1 },
            heights: opening.heights,
        }
    }

    fn mark_dirty(&mut self, slot: i32, edited: bool) {
        let s = &mut self.sections[slot];
        s.version += 1;
        s.dirty = true;
        s.edited |= edited;
        self.queue.add(slot, edited);
    }

    fn mark_clean(&mut self, slot: i32) {
        self.queue.remove(slot);
        let s = &mut self.sections[slot];
        s.dirty = false;
        s.edited = false;
        s.early = !self.chunks.with_neighbors(s.at[0], s.at[2]);
    }

    /// Every section of this chunk and the eight around it.
    fn around(&self, x: i32, z: i32) -> Vec<i32> {
        let columns = (0..9).map(|i| (x - 1 + i % 3, z - 1 + i / 3));
        columns.flat_map(|(x, z)| (self.heights.0..=self.heights.1).filter_map(move |y| self.sections.find([x, y, z]))).collect()
    }

    fn add_chunk(&mut self, x: i32, z: i32) {
        if !self.chunks.add(x, z) {
            return;
        }
        for y in self.heights.0..=self.heights.1 {
            self.sections.add([x, y, z]);
        }
        for slot in self.around(x, z) {
            // Build again once, when the last neighbour is there, and only what was built without it.
            let s = &self.sections[slot];
            let own = s.at[0] == x && s.at[2] == z;
            if own || ((!s.built || s.early) && self.chunks.with_neighbors(s.at[0], s.at[2])) {
                self.mark_dirty(slot, false);
            }
        }
    }

    fn chunk_lit(&mut self, x: i32, z: i32) {
        let waited = self.chunks.lit(x, z);
        if self.chunks.holds(x, z) {
            // A chunk already drawn was replaced: everything it touches may have changed.
            self.around(x, z).into_iter().for_each(|slot| self.mark_dirty(slot, false));
        } else if waited {
            self.add_chunk(x, z);
        }
    }

    /// Has the sections built again that crossed the distance for the simpler mesh.
    fn update_far(&mut self, frame: &Frame) {
        let cell = frame.view.camera.map(|c| (c / FAR_STEP).floor() as i64);
        if frame.far == self.far.distance && cell == self.far.cell {
            return;
        }
        self.far = FarDetail { cell, distance: frame.far };
        for slot in self.sections.slots() {
            let wanted = self.far_wanted(slot, frame);
            let s = &mut self.sections[slot];
            s.far_wanted = wanted;
            if s.mesh.is_none() {
                s.far_built = wanted; // nothing to draw: the same at any distance
            } else if s.built && wanted != s.far_built && !s.dirty {
                self.mark_dirty(slot, false);
            }
        }
    }

    fn far_wanted(&self, slot: i32, frame: &Frame) -> bool {
        let s = &self.sections[slot];
        let slack = match (s.built, s.far_built) {
            (false, _) => 0.0,
            (true, true) => -FAR_SLACK,
            (true, false) => FAR_SLACK,
        };
        frame.far > 0 && frame.view.away_sq(s.at).sqrt() > frame.far as f64 + slack
    }
}

impl Land {
    pub unsafe fn new(g: &mut Gpu, plain: bool, budget: i64, distance: i32, opening: &Opening) -> Land {
        Land {
            plain,
            storage: Storage::new(g, plain, budget, distance),
            tiles: Tiles::default(),
            kept: Kept::default(),
            world: World::new(opening),
            walker: Walker::default(),
            visible: Vec::new(),
            plan: Plan::default(),
            frame: None,
            sprites: Vec::new(),
            sprite_frame: 0,
        }
    }

    pub fn is_plain(&self) -> bool {
        self.plain
    }

    /// Starts from nothing, for a new world or settings.
    pub unsafe fn open(&mut self, g: &mut Gpu, opening: &Opening) {
        self.close(g);
        Workshop::open(opening.cache_bytes, tiles::most(g, opening.tile_size));
        self.world = World::new(opening);
        self.storage.forget_materials();
        self.tiles.reset(opening.tile_size);
    }

    pub unsafe fn close(&mut self, g: &mut Gpu) {
        Workshop::open(0, 0);
        for slot in self.world.sections.slots() {
            self.storage.release(g, &mut self.world.sections, slot);
        }
        self.world.sections = Sections::default();
        self.visible.clear();
        self.frame = None;
    }

    /// A chunk has come; building it waits for its light, or it would all be done twice.
    pub fn chunk_loaded(&mut self, x: i32, z: i32, lit: bool, now: i64) {
        if lit {
            self.world.add_chunk(x, z);
        } else {
            self.world.chunks.wait_for_light(x, z, now);
        }
    }

    pub fn chunk_lit(&mut self, x: i32, z: i32) {
        self.world.chunk_lit(x, z);
    }

    pub unsafe fn chunk_gone(&mut self, g: &mut Gpu, x: i32, z: i32) {
        if !self.world.chunks.remove(x, z) {
            return;
        }
        for y in self.world.heights.0..=self.world.heights.1 {
            if let Some(slot) = self.world.sections.find([x, y, z]) {
                self.world.queue.remove(slot);
                self.storage.release(g, &mut self.world.sections, slot);
                self.world.sections.remove(slot);
                self.visible.retain(|&v| v != slot);
            }
        }
        // Should this chunk come back changed, its neighbours' edges have to follow.
        for slot in self.world.around(x, z) {
            self.world.sections[slot].early = true;
        }
    }

    /// Something in a section changed.
    pub fn changed(&mut self, at: [i32; 3], edited: bool) {
        if let Some(slot) = self.world.sections.find(at) {
            self.world.mark_dirty(slot, edited);
        }
    }

    pub fn is_built(&self, at: [i32; 3]) -> bool {
        self.world.sections.find(at).is_some_and(|slot| self.world.sections[slot].built)
    }

    /// Takes in what changed and was built. `taken` gets the number of every job that came back, at most `most`, the
    /// section it was for, and whether it is drawn now.
    pub unsafe fn update(&mut self, g: &mut Gpu, frame: Frame, (taken, most): (&mut Vec<[i32; 3]>, usize)) -> Batch {
        self.frame = Some(frame);
        for (x, z) in self.world.chunks.overdue(frame.now) {
            self.world.add_chunk(x, z);
        }
        let deadline = Instant::now() + frame.budget;
        while taken.len() < most {
            let Some(result) = take_back(deadline) else { break };
            let used = self.apply(g, &result, frame.now);
            taken.push([result.number, result.job.slot, used as i32]);
        }
        self.sort(g, &frame.view, deadline);
        self.world.update_far(&frame);
        let in_flight = workshop::lock().as_ref().map_or(0, Workshop::in_flight) as i32;
        let World { sections, chunks, queue, .. } = &mut self.world;
        queue.next((sections, chunks), &frame.view, &self.visible, in_flight, frame.now)
    }

    unsafe fn apply(&mut self, g: &mut Gpu, result: &Finished, now: i64) -> bool {
        let job = &result.job;
        let sections = &mut self.world.sections;
        if !sections.holds(job.slot, job.serial) || job.version < sections[job.slot].applied {
            return false;
        }
        let s = &mut sections[job.slot];
        let seen_before = s.built || s.on_card;
        s.applied = job.version;
        s.built = true;
        s.far_built = job.far;
        s.entities = job.entities;
        sections.nodes[job.slot as usize].visibility = result.mesh.visibility;
        let fade_start = if seen_before { now - FADED_MS } else { now };
        self.storage.upload(g, sections, job.slot, (result.mesh.clone(), &result.order, job.camera, fade_start));
        true
    }

    /// Keeps see-through faces sorted from far to near as the camera moves.
    unsafe fn sort(&mut self, g: &mut Gpu, view: &View, deadline: Instant) {
        let sections = &mut self.world.sections;
        let due: Vec<i32> =
            self.visible.iter().copied().filter(|&slot| needs_sort(sections, slot, view)).take(SORTS_PER_FRAME).collect();
        for slot in due {
            let Some(mesh) = sections[slot].mesh.clone().filter(|_| Instant::now() < deadline) else { return };
            let order = far_to_near(&mesh, sections[slot].at, view.camera);
            self.storage.set_order(g, sections, slot, &order, view.camera);
        }
    }

    /// What Java needs to know of a section it may build: its place, and whether the player is waiting for it.
    pub fn candidate(&self, slot: i32) -> [i32; 5] {
        let s = &self.world.sections[slot];
        [slot, s.at[0], s.at[1], s.at[2], s.edited as i32]
    }

    /// A section holds nothing but air.
    pub unsafe fn is_air(&mut self, g: &mut Gpu, slot: i32) {
        self.world.mark_clean(slot);
        let sections = &mut self.world.sections;
        self.storage.release(g, sections, slot);
        sections.nodes[slot as usize].visibility = super::built::ALL_VISIBLE;
        let s = &mut sections[slot];
        s.applied = s.version;
        s.built = true;
        s.entities = false;
    }

    /// A builder was sent off with a copy of this section's blocks; returns the number of its job. `entities`: it has
    /// chests, signs or the like.
    pub fn send_builder(&mut self, slot: i32, entities: bool) -> i32 {
        let Some(frame) = self.frame else { return 0 };
        let edited = self.world.sections[slot].edited;
        self.world.mark_clean(slot);
        let far = self.world.far_wanted(slot, &frame);
        let s = &mut self.world.sections[slot];
        s.built_ms = frame.now;
        s.far_wanted = far;
        let job = Job { slot, serial: s.serial, version: s.version, at: s.at, far, edited, entities, camera: frame.view.camera };
        let early = !s.built && s.early;
        workshop::lock().as_mut().map_or(0, |shop| {
            shop.totals.early += early as i64;
            shop.give_out(job)
        })
    }

    /// The sections in view that have chests, signs or the like.
    pub fn with_entities(&self) -> impl Iterator<Item = i32> + '_ {
        self.visible.iter().copied().filter(|&slot| self.world.sections[slot].entities)
    }

    /// Finds out what shows this frame, and lists the draws for it.
    pub unsafe fn look(&mut self, g: &mut Gpu, occlusion: &mut Occlusion) {
        let Some(frame) = self.frame else { return };
        let view = &frame.view;
        self.find_visible(&frame);
        self.storage.begin_frame(g, &mut self.world.sections, &self.visible, view);
        let sections = &mut self.world.sections;
        let solid = |&slot: &i32| (sections[slot].at, sections[slot].mesh.as_ref().map_or(&[][..], |m| &m.occluders[..]));
        occlusion.raster(self.visible.iter().map(solid));
        let window = occlusion.window().filter(|_| frame.occlusion);
        let planes = planes(&frame.matrix);
        for &slot in &self.visible {
            let s = &mut sections[slot];
            s.mask = s.mesh.as_ref().map_or(ALL_GROUPS, |mesh| section_mask(window.as_ref(), &planes, view.camera, s.at, mesh));
        }
        self.plan.make(sections, &self.storage, &self.visible, view, &frame.style);
        if !self.plain {
            terrain::upload_commands(g, &self.plan.commands);
        }
    }

    fn find_visible(&mut self, frame: &Frame) {
        let sections = &mut self.world.sections;
        for &slot in &self.visible {
            sections[slot].in_view = false;
        }
        let look = Look { view: &frame.view, planes: planes(&frame.matrix), cave_culling: frame.cave_culling };
        match sections.find(frame.view.section) {
            Some(start) => self.walker.walk(&sections.nodes, start, &look, &mut self.visible),
            None => {
                // From above or below the world: everything in view.
                self.visible = sections.slots();
                self.visible.retain(|&slot| look.sees(sections[slot].at));
                self.visible.sort_by_key(|&slot| frame.view.sections_away_sq(sections[slot].at));
            }
        }
        for &slot in &self.visible {
            sections[slot].in_view = true;
        }
    }

    /// The animated textures in view, each once.
    pub fn sprites_in_view(&mut self) -> Vec<i32> {
        self.sprite_frame = self.sprite_frame.wrapping_add(1);
        let mut seen = Vec::new();
        for &slot in &self.plan.drawn {
            for &sprite in self.world.sections[slot].mesh.iter().flat_map(|m| &m.animated) {
                if self.sprites.len() <= sprite as usize {
                    self.sprites.resize(sprite as usize + 1, 0);
                }
                if std::mem::replace(&mut self.sprites[sprite as usize], self.sprite_frame) != self.sprite_frame {
                    seen.push(sprite);
                }
            }
        }
        seen
    }

    /// Draws the solid land, or the water and glass. With a `moment`, the picture kept of it may do. Returns below 0 when
    /// the card refused.
    pub unsafe fn draw(&mut self, g: &mut Gpu, mut pass: Pass, atlas: Atlas, moment: Option<Moment>) -> i32 {
        let Some(frame) = self.frame else { return 0 };
        let still = moment.filter(|_| frame.now - self.storage.last_upload > pass.fade_ms as i64);
        let still = still.map(|m| Moment { uploads: self.storage.uploads, ..m });
        if still.is_some_and(|m| self.kept.show(g, &m, &self.plan.commands)) {
            return 1;
        }
        if let Some(shop) = workshop::lock().as_ref() {
            self.tiles.sync(g, atlas, &shop.tiles.list);
        }
        pass.plain = self.plain;
        pass.atlas = atlas;
        pass.tiles = (self.tiles.texture, self.tiles.size.max(1));
        pass.materials = self.storage.material_texture(g);
        pass.index_buffer = self.storage.index_buffer(g);
        let camera = frame.view.camera;
        pass.camera_block = camera.map(|c| c.floor() as i32);
        pass.camera_fraction = camera.map(|c| (c - c.floor()) as f32);
        pass.kinds = std::array::from_fn(|kind| KindDraws {
            buffers: self.storage.buffers(g, kind),
            span: self.plan.spans[kind],
            segments: self.plan.segments[kind],
        });
        let result = terrain::render(g, &pass, &self.plan.commands, &self.plan.segment_ends);
        if still.is_some() {
            self.kept.keep(g, pass.target);
        }
        result
    }

    /// Whether nothing is being built or could be. Sections at the edge wait for neighbours that may never come.
    pub fn all_built(&self) -> bool {
        let idle = workshop::lock().as_ref().is_none_or(|shop| shop.in_flight() == 0);
        idle && self.world.queue.ready() == 0
    }

    /// In the order LandStats.java names them.
    pub fn stats(&self) -> [i64; STATS] {
        let mut out = [0; STATS];
        let sections = &self.world.sections;
        out[0] = self.visible.len() as i64;
        out[1] = self.visible.iter().filter(|&&slot| !sections[slot].built).count() as i64;
        out[2] = self.visible.iter().filter(|&&slot| sections[slot].on_card).count() as i64;
        out[3] = (self.plan.commands.len() / super::plan::COMMAND_INTS) as i64;
        out[4] = self.plan.runs;
        for kind in 0..KINDS {
            out[5 + kind] = self.plan.quads(kind);
        }
        out[10] = self.plan.groups_skipped;
        out[11] = self.plan.water_missing;
        out[12] = self.world.queue.ready() as i64;
        out[13] = self.world.queue.waiting() as i64;
        let s = &self.storage;
        out[14..19].copy_from_slice(&[s.used_bytes(), s.budget, s.only_in_memory, s.evicted, s.restored]);
        if let Some(shop) = workshop::lock().as_ref() {
            let t = shop.totals;
            out[19] = shop.in_flight() as i64;
            out[20..23].copy_from_slice(&shop.cache_use());
            out[23..29].copy_from_slice(&[t.built, t.early, t.nanos, t.faces, t.merged.0, t.merged.1]);
        }
        out[29] = (5..5 + TRANSLUCENT).map(|i| out[i]).sum();
        out
    }
}

/// The next finished mesh, or None once the time is up.
fn take_back(deadline: Instant) -> Option<Finished> {
    workshop::lock().as_mut()?.take_back(Instant::now() < deadline)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn world() -> World {
        World::new(&Opening { heights: (0, 1), builders: 2, cache_bytes: 0, tile_size: 16 })
    }

    fn frame(x: f64, far: i32) -> Frame {
        Frame {
            view: View::new([x, 8.0, 8.0], 8),
            now: 0,
            matrix: [0.0; 16],
            cave_culling: true,
            far,
            occlusion: false,
            budget: Duration::ZERO,
            style: Style::default(),
        }
    }

    fn build(world: &mut World, slot: i32) {
        world.mark_clean(slot);
        world.sections[slot].built = true;
    }

    #[test]
    fn a_chunk_has_what_was_built_without_it_built_again() {
        let mut w = world();
        for i in 0..8 {
            w.add_chunk(i % 3 - 1, i / 3 - 1);
        }
        let middle = w.sections.find([0, 0, 0]).unwrap();
        build(&mut w, middle);
        assert!(w.sections[middle].early);
        w.add_chunk(1, 1);
        assert!(w.sections[middle].dirty);
        build(&mut w, middle);
        assert!(!w.sections[middle].early);
    }

    #[test]
    fn light_decides_when_a_chunk_is_added() {
        let mut w = world();
        w.chunk_lit(0, 0);
        assert!(w.sections.slots().is_empty(), "nobody waited for it");
        w.chunks.wait_for_light(0, 0, 0);
        w.chunk_lit(0, 0);
        assert_eq!(w.sections.slots().len(), 2);
        let slot = w.sections.slots()[0];
        build(&mut w, slot);
        w.chunk_lit(0, 0);
        assert!(w.sections[slot].dirty, "the chunk was replaced");
    }

    #[test]
    fn far_sections_change_with_some_slack() {
        let mut w = world();
        w.add_chunk(4, 0);
        let slot = w.sections.find([4, 0, 0]).unwrap();
        build(&mut w, slot);
        w.sections[slot].mesh = Some(Default::default());
        // Its middle is at x = 72: 64 away, then 72.5.
        w.update_far(&frame(8.0, 60));
        assert!(!w.sections[slot].dirty);
        w.update_far(&frame(-0.5, 60));
        assert!(w.sections[slot].dirty && w.sections[slot].far_wanted);
    }
}
