//! The C functions for the land. All but those of the builders are called by Minecraft's render thread only.

use crate::gpu::kept::{Moment, Target};
use crate::gpu::terrain::{Pass, Sampling, Stretch};
use crate::gpu::tiles::{Atlas, NO_TILE};
use crate::gpu::{self, Gpu};
use crate::mesh::Inputs;
use crate::scene::land::{Frame, Land, Opening, STATS};
use crate::scene::occlusion::{Eye, Occlusion, Wishes};
use crate::scene::place::View;
use crate::scene::plan::Style;
use crate::scene::workshop;
use crate::{copy_str, guard, sl, sl_mut};
use std::cell::UnsafeCell;
use crate::clouds::{Clouds, Cone, Map, Spot, FACE_BYTES};
use crate::tune::hiding::Way;
use crate::tune::tuner::{Tick, Tuner};
use crate::tune::variant::{self, Variant};
use std::time::{Duration, Instant};

/// What only the render thread touches.
struct Own<T>(UnsafeCell<Option<T>>);

unsafe impl<T> Sync for Own<T> {}

static LAND: Own<Land> = Own(UnsafeCell::new(None));
static OCCLUSION: Own<Occlusion> = Own(UnsafeCell::new(None));
static TUNER: Own<Tuner> = Own(UnsafeCell::new(None));
static CLOUDS: Own<(Cone, Clouds)> = Own(UnsafeCell::new(None));

unsafe fn land() -> Option<(&'static mut Gpu, &'static mut Land)> {
    gpu::get().zip((*LAND.0.get()).as_mut())
}

unsafe fn occlusion() -> &'static mut Occlusion {
    (*OCCLUSION.0.get()).get_or_insert_with(Occlusion::default)
}

unsafe fn tuner() -> &'static mut Tuner {
    (*TUNER.0.get()).get_or_insert_with(Tuner::default)
}

unsafe fn clouds() -> &'static mut (Cone, Clouds) {
    (*CLOUDS.0.get()).get_or_insert_with(|| (Cone::ALL, Clouds::default()))
}

/// As many of these as fit, one after the other; returns how many.
unsafe fn hand_over<const N: usize>(rows: &[[i32; N]], out: *mut i32, most: i32) -> i32 {
    let n = rows.len().min(most.max(0) as usize);
    sl_mut(out, n * N).copy_from_slice(rows[..n].as_flattened());
    n as i32
}

// ------------------------------------------------------------------ what hides what

/// A new frame, seen like this.
#[no_mangle]
pub unsafe extern "C" fn thorium_occlusion_begin(matrix: *const f32, camera: *const f64, wishes: i32) {
    guard((), || {
        let wish = |bit: i32| wishes >> bit & 1 != 0;
        let comparing = tuner().running();
        let (m, c) = (sl(matrix, 16), sl(camera, 3));
        let eye = Eye { matrix: std::array::from_fn(|i| m[i]), camera: [c[0], c[1], c[2]], zero_to_one: wish(2) };
        occlusion().begin(gpu::get(), eye, Wishes { enabled: wish(0), raster: wish(1), comparing });
    })
}

/// Whether the land hides the box from (x, y, z) to (x, y, z).
#[no_mangle]
pub unsafe extern "C" fn thorium_occlusion_hides(corners: *const f64) -> i32 {
    guard(0, || {
        let c = sl(corners, 6);
        occlusion().window().is_some_and(|w| w.hides(std::array::from_fn(|i| c[i]))) as i32
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_occlusion_capture(depth: i32, width: i32, height: i32) -> i32 {
    guard(-1, || gpu::get().map_or(0, |g| if occlusion().capture(g, depth as u32, width, height) { 0 } else { -1 }))
}

#[no_mangle]
pub unsafe extern "C" fn thorium_occlusion_reset() {
    guard((), || occlusion().reset(gpu::get()))
}

// ------------------------------------------------------------------ the land

/// Called once. `plain` is for old cards; `budget` is how much of the card's memory to use. Returns below 0 if the card
/// refused.
#[no_mangle]
pub unsafe extern "C" fn thorium_land_create(plain: i32, budget: i64, distance: i32) -> i32 {
    guard(-1, || {
        let Some(g) = gpu::get() else { return -1 };
        if gpu::terrain::create(g) < 0 {
            return -1;
        }
        let nothing = Opening { heights: (0, -1), builders: 1, cache_bytes: 0, tile_size: 1 };
        let name = g.renderer().to_lowercase();
        g.on_processor = ["llvmpipe", "softpipe", "software"].iter().any(|known| name.contains(known));
        *TUNER.0.get() = Some(Tuner::new(plain != 0));
        *LAND.0.get() = Some(Land::new(g, plain != 0, budget, distance, &nothing));
        0
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_land_open(lowest: i32, highest: i32, builders: i32, cache_bytes: i64, tile_size: i32) {
    guard((), || {
        if let Some((g, land)) = land() {
            land.open(g, &Opening { heights: (lowest, highest), builders, cache_bytes: cache_bytes.max(0) as usize, tile_size });
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_land_close() {
    guard((), || {
        if let Some((g, land)) = land() {
            land.close(g);
        }
    })
}

/// What happened to a chunk: 0 it came without its light, 1 it came with it, 2 its light came, 3 it is gone.
#[no_mangle]
pub unsafe extern "C" fn thorium_land_chunk(x: i32, z: i32, what: i32, now: i64) {
    guard((), || {
        if let Some((g, land)) = land() {
            match what {
                0 | 1 => land.chunk_loaded(x, z, what == 1, now),
                2 => land.chunk_lit(x, z),
                _ => land.chunk_gone(g, x, z),
            }
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_land_changed(x: i32, y: i32, z: i32, edited: i32) {
    guard((), || {
        if let Some((_, land)) = land() {
            land.changed([x, y, z], edited != 0);
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_land_is_built(x: i32, y: i32, z: i32) -> i32 {
    guard(0, || land().is_some_and(|(_, land)| land.is_built([x, y, z])) as i32)
}

/// The numbers come as: camera (3), view distance in chunks, Minecraft's clock, cave culling, distance of the simpler
/// mesh, occlusion, milliseconds for chunk work, face culling, plant distance, ends of the fog (2).
unsafe fn frame(numbers: *const f64, matrix: *const f32, plain: bool, variant: &Variant) -> Frame {
    let (n, m) = (sl(numbers, 13), sl(matrix, 16));
    let style = Style {
        gap: variant.gap_for(plain) as i64,
        exact: plain,
        regions: variant.regions,
        face_culling: n[9] != 0.0,
        detail: n[10] as i32,
        fog_edge: n[11] as f32,
        fog_around: n[12] as f32,
    };
    Frame {
        view: View::new([n[0], n[1], n[2]], n[3] as i32),
        now: n[4] as i64,
        matrix: std::array::from_fn(|i| m[i]),
        cave_culling: n[5] != 0.0,
        far: n[6] as i32,
        occlusion: n[7] != 0.0,
        budget: Duration::from_secs_f64((n[8] / 1000.0).clamp(0.0, 1.0)),
        style,
    }
}

/// Takes in what changed and was built. `taken` gets (job, section, whether it is drawn) of every job that came back,
/// `found` (section, x, y, z, edited) of what to build next, both at most `most` times. `counts` gets how many of each,
/// and how many builders may be sent.
#[no_mangle]
pub unsafe extern "C" fn thorium_land_update(
    numbers: *const f64,
    matrix: *const f32,
    taken: *mut i32,
    found: *mut i32,
    most: i32,
    counts: *mut i32,
) {
    guard((), || {
        let Some((g, land)) = land() else { return };
        let frame = frame(numbers, matrix, land.is_plain(), &tuner().variant);
        let mut back = Vec::new();
        let batch = land.update(g, frame, (&mut back, most.max(0) as usize));
        let rows: Vec<[i32; 5]> = batch.slots.iter().take(most.max(0) as usize).map(|&slot| land.candidate(slot)).collect();
        let n = [hand_over(&back, taken, most), hand_over(&rows, found, most), batch.limit];
        sl_mut(counts, 3).copy_from_slice(&n);
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_land_is_air(section: i32) {
    guard((), || {
        if let Some((g, land)) = land() {
            land.is_air(g, section);
        }
    })
}

/// Returns the number of the job.
#[no_mangle]
pub unsafe extern "C" fn thorium_land_send_builder(section: i32, entities: i32) -> i32 {
    guard(0, || land().map_or(0, |(_, land)| land.send_builder(section, entities != 0)))
}

/// Finds out what shows. `sprites` gets the animated textures in view, `entities` the sections in view with chests and
/// the like, both at most `most`; `counts` how many of each.
#[no_mangle]
pub unsafe extern "C" fn thorium_land_look(sprites: *mut i32, entities: *mut i32, most: i32, counts: *mut i32) {
    guard((), || {
        let Some((g, land)) = land() else { return };
        land.look(g, occlusion());
        let seen: Vec<[i32; 1]> = land.sprites_in_view().into_iter().map(|s| [s]).collect();
        let with: Vec<[i32; 1]> = land.with_entities().map(|s| [s]).collect();
        sl_mut(counts, 2).copy_from_slice(&[hand_over(&seen, sprites, most), hand_over(&with, entities, most)]);
    })
}

const DRAW_INTS: usize = 24;
/// How many faces at a time a renderer gets that wants them bit by bit.
const PIECE: usize = 4096;

/// Draws one pass. The order of the numbers is FrameBlock.java's.
#[no_mangle]
pub unsafe extern "C" fn thorium_land_draw(ints: *const i32, floats: *const f32) -> i32 {
    guard(-1, || {
        let Some((g, land)) = land() else { return 0 };
        let start = Instant::now();
        let variant = tuner().variant;
        g.hand_over = land.is_plain() && variant.in_pieces(g.on_processor);
        let (p, f) = (sl(ints, DRAW_INTS), sl(floats, 17));
        let stretch = |at: usize| Stretch { buffer: p[at] as u32, from: p[at + 1] as isize, bytes: p[at + 2] as isize };
        let target = Target { color: p[1] as u32, depth: p[2] as u32, width: p[3], height: p[4] };
        let pass = Pass {
            translucent: p[0] != 0,
            target,
            sky: p[5].max(0) as u32,
            fog: stretch(6),
            projection: stretch(9),
            lightmap: p[16] as u32,
            sampling: Sampling {
                fast: if p[17] == 0 { 0 } else { 1 + (variant.sampling == variant::Sampling::NearestMip) as i32 },
                smooth: p[18] != 0,
                anisotropy: if variant.sampling == variant::Sampling::Normal { p[19] } else { 1 },
                simple_mip: variant.sampling == variant::Sampling::SimpleMip,
            },
            water_mask: p[20].max(0) as u32,
            piece_quads: if g.hand_over { PIECE } else { 0 },
            time: p[21],
            view: std::array::from_fn(|i| f[i]),
            fade_ms: f[16],
            ..Pass::default()
        };
        let atlas = Atlas { texture: p[12] as u32, width: p[13], height: p[14], levels: p[15] };
        let moment = Moment { target, sky: pass.sky, view: pass.view, tick: p[23], variant, ..Moment::default() };
        // Not while the ways of drawing are compared: the kept picture costs the same in all of them.
        let keep = p[22] != 0 && !tuner().running();
        let result = land.draw(g, pass, atlas, keep.then_some(moment));
        tuner().draw_nanos += start.elapsed().as_nanos() as i64;
        result
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_land_stats(out: *mut i64) {
    guard((), || {
        if let Some((_, land)) = land() {
            sl_mut(out, STATS).copy_from_slice(&land.stats());
        }
    })
}

/// What the log should say, a line each.
#[no_mangle]
pub unsafe extern "C" fn thorium_land_notes(out: *mut u8, cap: i32) -> i32 {
    guard(0, || gpu::get().map_or(0, |g| copy_str(&g.take_notes(), out, cap)))
}

// ------------------------------------------------------------------ the tuner

/// Draws the land the way an earlier tuning found.
#[no_mangle]
pub unsafe extern "C" fn thorium_tuner_restore(text: *const u8, length: i32) {
    guard((), || {
        let text = String::from_utf8_lossy(sl(text, length.max(0) as usize));
        tuner().set(Variant::decode(&text));
        tuner().rebuild = false;
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_tuner_start(now: i64) {
    guard((), || tuner().start(now))
}

#[no_mangle]
pub unsafe extern "C" fn thorium_tuner_stop() {
    guard((), || tuner().stop())
}

/// Called after every frame. `held` is whether the game is paused or in the background, `hides` whether the player wants
/// hidden things left out; `card_ms` is how long the card takes for the land, below 0 if that isn't known. Returns bits:
/// 1 it is tuning, 2 the world has to be built again; and above them, unless 0, one more than the [`Way`] to hide things
/// from now on.
#[no_mangle]
pub unsafe extern "C" fn thorium_tuner_frame(now: i64, held: i32, hides: i32, card_ms: f64) -> i32 {
    guard(0, || {
        let tuner = tuner();
        if tuner.running() {
            let all_built = land().is_some_and(|(_, land)| land.all_built());
            let card_ms = (card_ms >= 0.0).then_some(card_ms);
            tuner.frame(Tick { now, held: held != 0, all_built, card_ms }, hides != 0);
        }
        let way = match tuner.way.take() {
            None => 0,
            Some(Way::Card) => 1,
            Some(Way::Processor) => 2,
            Some(Way::Off) => 3,
        };
        tuner.running() as i32 | (std::mem::take(&mut tuner.rebuild) as i32) << 1 | way << 2
    })
}

/// 0 what to tell the player now, 1 the way the land is drawn for the config file, 2 the same in words, 3 what the last
/// tuning measured.
#[no_mangle]
pub unsafe extern "C" fn thorium_tuner_text(which: i32, out: *mut u8, cap: i32) -> i32 {
    guard(0, || {
        let tuner = tuner();
        let text = match which {
            0 => std::mem::take(&mut tuner.lines).join("\n"),
            1 => tuner.variant.encode(),
            2 => tuner.variant.describe(),
            _ => tuner.last_table.join("\n"),
        };
        copy_str(&text, out, cap)
    })
}

// ------------------------------------------------------------------ the clouds

/// Follows the camera, which looks along (x, y, z) at clouds that begin `bottom` above it; `half_angle` is from the
/// middle of the screen to its corner. Returns whether the clouds must be built again.
#[no_mangle]
pub unsafe extern "C" fn thorium_clouds_follow(x: f64, y: f64, z: f64, bottom: f64, half_angle: f64) -> i32 {
    guard(1, || clouds().0.follow([x, y, z], bottom, half_angle) as i32)
}

#[no_mangle]
pub unsafe extern "C" fn thorium_clouds_may_show(x: i32, z: i32) -> i32 {
    guard(1, || clouds().0.may_show(x, z) as i32)
}

/// Writes the faces of the clouds; returns how many bytes. The numbers are the width and height of Minecraft's map of
/// them, the camera's cell (x, z), how many cells around it to draw, the direction and flags of the flat side it sees,
/// whether there are walls, and the room in `out`.
#[no_mangle]
pub unsafe extern "C" fn thorium_clouds_build(cells: *const i64, numbers: *const i32, out: *mut u8) -> i32 {
    guard(0, || {
        let &[width, height, x, z, radius, face, walls, cap] = sl(numbers, 8) else { return 0 };
        let map = Map { cells: sl(cells, (width * height).max(0) as usize), width, height };
        let (cone, clouds) = clouds();
        let faces = clouds.build(&map, Spot { x, z, radius, face, walls: walls != 0 }, cone);
        let fit = faces.len().min(cap.max(0) as usize) / FACE_BYTES * FACE_BYTES;
        sl_mut(out, fit).copy_from_slice(&faces[..fit]);
        fit as i32
    })
}

// ------------------------------------------------------------------ the builders, on any thread

/// A texture got a number. Those that stand still and have the usual size also get a tile, which comes from this place in
/// the atlas. Returns whether it has one.
#[no_mangle]
pub extern "C" fn thorium_land_texture(number: i32, repeats: i32, u: f32, v: f32) -> i32 {
    guard(0, || {
        workshop::lock().as_mut().map_or(0, |shop| {
            let tile = if repeats != 0 { shop.tiles.add([u, v]) } else { NO_TILE };
            shop.materials.set_tile(number.max(0) as usize, tile);
            (tile != NO_TILE) as i32
        })
    })
}

#[no_mangle]
pub extern "C" fn thorium_build_begin() {
    guard((), workshop::begin)
}

/// What is left to do: 0 nothing, as there was a mesh made before from the same blocks; 1 a whole mesh; 2 the simpler one
/// for far away.
#[no_mangle]
pub unsafe extern "C" fn thorium_build_reuse(job: i32, ids: *const i32, light: *const u8) -> i32 {
    guard(0, || workshop::reuse(job, sl(ids, 5832), sl(light, 5832)))
}

/// A section whose building goes wrong shows nothing.
fn or_fail(job: i32, work: impl FnOnce()) {
    let fine = guard(false, || {
        work();
        true
    });
    if !fine {
        thorium_build_fail(job);
    }
}

/// Nothing to draw, but the section still has to say which of its sides see each other.
#[no_mangle]
pub unsafe extern "C" fn thorium_build_empty(job: i32, free: *const i32) {
    or_fail(job, || workshop::build(job, sl(free, 256), &[], None))
}

#[no_mangle]
pub unsafe extern "C" fn thorium_build_run(
    job: i32,
    free: *const i32,
    animated: *const i32,
    counts: *const i32,
    cells: *const i32,
    quads: *const i32,
    fluids: *const i32,
    flags: *const i32,
    light: *const u8,
    shade: *const f32,
    fluid_group: *const i32,
    fluid_height: *const f32,
) {
    or_fail(job, || {
        let n = sl(counts, 4);
        let inputs = Inputs {
            cells: sl(cells, n[1].max(0) as usize * 16),
            quads: sl(quads, n[2].max(0) as usize * 32),
            fluids: sl(fluids, n[3].max(0) as usize * 24),
            flags: sl(flags, 5832),
            light: sl(light, 5832),
            shade: sl(shade, 6),
            group: sl(fluid_group, 5832),
            height: sl(fluid_height, 5832),
        };
        workshop::build(job, sl(free, 256), sl(animated, n[0].max(0) as usize), Some(&inputs));
    })
}

/// The section's blocks could not be read.
#[no_mangle]
pub extern "C" fn thorium_build_fail(job: i32) {
    guard((), || workshop::fail(job))
}
