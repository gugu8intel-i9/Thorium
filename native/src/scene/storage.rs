//! Keeps every built section in memory, and as many as fit on the graphics card. Sections out of view make room when it
//! is full, and come back from memory when they are seen again.

use super::arena::Arena;
use super::built::{is_grid, BuiltMesh, FREE_CUTOUT, GRID_INTS, GRID_SKIP, KINDS, TRANSLUCENT};
use super::place::{middle, View};
use super::sections::{Sections, NOWHERE};
use super::workshop::{self, far_to_near};
use crate::gpu::{gl, mirror, Gpu};
use std::sync::Arc;

/// Half an ordinary face, so that two kinds of faces fit the same buffers.
const FREE_UNIT_INTS: usize = 8;
const PAGE_BYTES: i64 = 4096;
/// Whole pages only matter where the shader looks the section up by page; plain vertices carry it themselves.
const VERTEX_PAGE_UNITS: i64 = 8;
const FIRST_SOLID_UNITS: i64 = 1 << 19;
const FIRST_UNITS: i64 = 1 << 17;
const MOST_FIRST_UNITS: i64 = 1_500_000;
const SOLID_PER_COLUMN: i64 = 3400;
const PLANTS_PER_COLUMN: i64 = 1000;
const FIRST_INDICES: i64 = 1 << 20;
const FIRST_MATERIALS: i64 = 4096;
const GROW_BYTES_PER_FRAME: i64 = 8 << 20;
const RESTORE_BYTES_PER_FRAME: i64 = 16 << 20;
const QUADS: [&str; KINDS] =
    ["Thorium solid faces", "Thorium cutout faces", "Thorium solid models", "Thorium cutout models", "Thorium translucent faces"];

pub fn unit_ints(kind: usize) -> usize {
    if is_grid(kind) {
        GRID_INTS
    } else {
        FREE_UNIT_INTS
    }
}

fn unit_bytes(kind: usize) -> i64 {
    unit_ints(kind) as i64 * 4
}

/// Four corners of 16 bytes for a whole block face, two of 24 for half of any other.
fn vertex_unit_bytes(kind: usize) -> i64 {
    if is_grid(kind) {
        64
    } else {
        48
    }
}

/// How many units a mesh has of a kind.
pub fn units(mesh: &BuiltMesh, kind: usize) -> i64 {
    (mesh.faces[kind].len() / unit_ints(kind)) as i64
}

pub struct Storage {
    /// Plain vertices for old cards; otherwise the shaders read the faces and look up whose they are by page.
    plain: bool,
    pub budget: i64,
    faces: Vec<Arena>,
    pages: Vec<Arena>,
    indices: Arena,
    materials: Arena,
    entries: Vec<[f32; 4]>,
    frame: u32,
    camera: [f64; 3],
    scratch: Vec<u32>,
    /// Counts the meshes sent to the card.
    pub uploads: u64,
    /// When the last mesh began to fade in.
    pub last_upload: i64,
    pub only_in_memory: i64,
    pub evicted: i64,
    pub restored: i64,
    full_warned: bool,
}

impl Storage {
    pub unsafe fn new(g: &mut Gpu, plain: bool, budget: i64, distance: i32) -> Storage {
        let mut faces = Vec::new();
        let mut pages = Vec::new();
        for kind in 0..KINDS {
            if plain {
                let units = first_plain_units(kind, budget, distance);
                faces.push(Arena::new(g, QUADS[kind], vertex_unit_bytes(kind), units, 0));
                continue;
            }
            let units = if kind == 0 { FIRST_SOLID_UNITS } else { FIRST_UNITS };
            let word = if is_grid(kind) { GRID_SKIP } else { 0 };
            faces.push(Arena::new(g, QUADS[kind], unit_bytes(kind), units, gl::RGBA32UI).keep_cleared(g, word));
            pages.push(Arena::new(g, "Thorium pages", 16, units * unit_bytes(kind) / PAGE_BYTES, gl::RGBA32I));
        }
        Storage {
            plain,
            budget,
            faces,
            pages,
            indices: Arena::new(g, "Thorium face order", 4, FIRST_INDICES, 0),
            materials: Arena::new(g, "Thorium materials", 16, FIRST_MATERIALS, gl::RGBA32F),
            entries: Vec::new(),
            frame: 0,
            camera: [0.0; 3],
            scratch: Vec::new(),
            uploads: 0,
            last_upload: 0,
            only_in_memory: 0,
            evicted: 0,
            restored: 0,
            full_warned: false,
        }
    }

    pub fn index_buffer(&self, g: &Gpu) -> u32 {
        self.indices.buffer(g)
    }

    pub fn material_texture(&self, g: &Gpu) -> u32 {
        self.materials.texture(g)
    }

    /// For each kind: the vertices, or the textures with the faces and with whose the pages are.
    pub fn buffers(&self, g: &Gpu, kind: usize) -> [u32; 3] {
        if self.plain {
            [self.faces[kind].buffer(g), 0, 0]
        } else {
            [0, self.faces[kind].texture(g), self.pages[kind].texture(g)]
        }
    }

    pub fn used_bytes(&self) -> i64 {
        self.faces.iter().map(Arena::used_bytes).sum()
    }

    /// How far one kind may grow with the others as big as they are.
    fn room_for(&self, kind: usize) -> i64 {
        let others: i64 = (0..KINDS).filter(|&k| k != kind).map(|k| self.faces[k].planned_bytes()).sum();
        (self.budget - others).max(0)
    }

    pub fn rounded(&self, mesh: &BuiltMesh, kind: usize) -> i64 {
        let page = if self.plain { VERTEX_PAGE_UNITS } else { PAGE_BYTES / unit_bytes(kind) };
        (units(mesh, kind) + page - 1) / page * page
    }

    /// Sends the materials found since the last time.
    pub unsafe fn sync_materials(&mut self, g: &mut Gpu) {
        let from = self.entries.len();
        if let Some(shop) = workshop::lock().as_ref() {
            self.entries.extend_from_slice(shop.materials.entries.get(from..).unwrap_or(&[]));
        }
        if self.entries.len() > from {
            self.materials.ensure(g, self.entries.len() as i64);
            self.materials.upload(g, from as i64, &self.entries[from..]);
        }
    }

    /// For a new world, whose materials have other numbers.
    pub fn forget_materials(&mut self) {
        self.entries.clear();
    }

    /// Puts a new mesh in place of the section's old one. `order` lists its see-through faces as seen from `camera`.
    pub unsafe fn upload(&mut self, g: &mut Gpu, sections: &mut Sections, slot: i32, new: (Arc<BuiltMesh>, &[i32], [f64; 3], i64)) {
        let (mesh, order, camera, fade_start) = new;
        self.release(g, sections, slot);
        if mesh.is_empty() {
            return;
        }
        self.last_upload = self.last_upload.max(fade_start);
        sections[slot].fade_start = fade_start;
        sections[slot].mesh = Some(mesh);
        self.only_in_memory += 1;
        self.place(g, sections, slot, order, camera);
    }

    /// Notes what is in view, and brings back from memory what is missing, a little each frame.
    pub unsafe fn begin_frame(&mut self, g: &mut Gpu, sections: &mut Sections, visible: &[i32], view: &View) {
        self.sync_materials(g);
        self.camera = view.camera;
        self.frame = self.frame.wrapping_add(1);
        for &slot in visible {
            sections[slot].seen = self.frame;
        }
        if self.plain {
            for kind in 0..KINDS {
                let room = self.room_for(kind);
                self.faces[kind].grow_ahead(g, room, GROW_BYTES_PER_FRAME);
            }
        }
        if self.only_in_memory > 0 {
            self.restore(g, sections, visible);
        }
    }

    unsafe fn restore(&mut self, g: &mut Gpu, sections: &mut Sections, visible: &[i32]) {
        let mut left = RESTORE_BYTES_PER_FRAME;
        for &slot in visible {
            let section = &sections[slot];
            let Some(mesh) = section.mesh.clone().filter(|_| !section.on_card) else { continue };
            left -= self.memory_bytes(&mesh);
            let order = far_to_near(&mesh, section.at, self.camera);
            if !self.place(g, sections, slot, &order, self.camera) {
                return;
            }
            self.restored += 1;
            if left <= 0 {
                return;
            }
        }
    }

    fn memory_bytes(&self, mesh: &BuiltMesh) -> i64 {
        (0..KINDS).map(|kind| self.rounded(mesh, kind) * unit_bytes(kind)).sum()
    }

    /// Copies a section from memory to the card, if there is or can be made room.
    unsafe fn place(&mut self, g: &mut Gpu, sections: &mut Sections, slot: i32, order: &[i32], camera: [f64; 3]) -> bool {
        let Some(mesh) = sections[slot].mesh.clone() else { return false };
        for kind in 0..KINDS {
            let units = self.rounded(&mesh, kind);
            if units == 0 {
                continue;
            }
            let Some(offset) = self.make_room(g, sections, kind, units) else {
                self.give_back(g, sections, slot, &mesh);
                self.warn_full(g);
                return false;
            };
            sections[slot].offsets[kind] = offset;
        }
        self.uploads += 1;
        for kind in 0..KINDS {
            if sections[slot].offsets[kind] != NOWHERE {
                self.send(g, sections, slot, &mesh, kind);
            }
        }
        sections[slot].on_card = true;
        self.only_in_memory -= 1;
        if !order.is_empty() {
            self.set_order(g, sections, slot, order, camera);
        }
        true
    }

    unsafe fn warn_full(&mut self, g: &mut Gpu) {
        if !std::mem::replace(&mut self.full_warned, true) {
            g.note(format!(
                "Thorium VRAM budget ({} MB) is too small for what is on screen; lower the render distance or raise \"vramBudgetMB\"",
                self.budget >> 20
            ));
        }
    }

    unsafe fn make_room(&mut self, g: &mut Gpu, sections: &mut Sections, kind: usize, units: i64) -> Option<i64> {
        loop {
            let room = self.room_for(kind);
            if let Some(offset) = self.faces[kind].allocate(g, units, room) {
                return Some(offset);
            }
            let bytes = units * if self.plain { vertex_unit_bytes(kind) } else { unit_bytes(kind) };
            let overfull = self.used_bytes() + bytes - self.budget * 9 / 10;
            let victims = self.victims(sections, kind, bytes.max(overfull));
            if victims.is_empty() {
                return None;
            }
            for &victim in &victims {
                self.drop_from_card(g, sections, victim);
            }
            self.only_in_memory += victims.len() as i64;
            self.evicted += victims.len() as i64;
        }
    }

    /// The farthest sections out of view that hold this kind of face, enough of them to free that many bytes if there
    /// are.
    fn victims(&self, sections: &Sections, kind: usize, bytes: i64) -> Vec<i32> {
        let mut found: Vec<(i32, f64, i64)> = Vec::new();
        for slot in sections.slots() {
            let s = &sections[slot];
            if let Some(mesh) = s.mesh.as_ref().filter(|_| s.on_card && s.seen != self.frame && s.offsets[kind] != NOWHERE) {
                found.push((slot, super::place::distance_sq(middle(s.at), self.camera), self.memory_bytes(mesh)));
            }
        }
        found.sort_by(|a, b| b.1.total_cmp(&a.1));
        let mut freed = 0;
        let farthest_first = found.into_iter().take_while(|&(_, _, size)| {
            freed += size;
            freed - size < bytes
        });
        farthest_first.map(|(slot, _, _)| slot).collect()
    }

    unsafe fn send(&mut self, g: &mut Gpu, sections: &Sections, slot: i32, mesh: &BuiltMesh, kind: usize) {
        let (section, faces) = (&sections[slot], &mesh.faces[kind]);
        let origin = section.origin();
        let owner = [origin[0], origin[1], origin[2], section.fade_start as i32];
        let mut out = std::mem::take(&mut self.scratch);
        out.clear();
        if self.plain {
            if is_grid(kind) {
                self.sync_materials(g);
            }
            mirror::convert(kind as i32, faces, units(mesh, kind) as usize, owner, self.entries.as_flattened(), &mut out);
        } else {
            out.extend_from_slice(faces);
            let spare = (self.rounded(mesh, kind) - units(mesh, kind)) as usize * unit_ints(kind);
            let word = if is_grid(kind) { GRID_SKIP } else { 0 };
            out.extend((0..spare).map(|i| if i % GRID_INTS == 0 { word } else { 0 }));
            self.write_pages(g, section.offsets[kind], self.rounded(mesh, kind), kind, owner);
        }
        self.faces[kind].upload(g, section.offsets[kind], &out);
        self.scratch = out;
    }

    /// Tells the shaders whose these pages are; all zero means nobody's.
    unsafe fn write_pages(&mut self, g: &mut Gpu, offset: i64, units: i64, kind: usize, owner: [i32; 4]) {
        if self.plain {
            return;
        }
        let page = PAGE_BYTES / unit_bytes(kind);
        self.pages[kind].ensure(g, self.faces[kind].capacity() / page);
        self.pages[kind].upload(g, offset / page, &vec![owner; (units / page) as usize]);
    }

    unsafe fn give_back(&mut self, g: &mut Gpu, sections: &mut Sections, slot: i32, mesh: &BuiltMesh) {
        for kind in 0..KINDS {
            let offset = std::mem::replace(&mut sections[slot].offsets[kind], NOWHERE);
            if offset != NOWHERE {
                let units = self.rounded(mesh, kind);
                self.write_pages(g, offset, units, kind, [0; 4]);
                self.faces[kind].free(g, offset, units);
            }
        }
    }

    unsafe fn drop_from_card(&mut self, g: &mut Gpu, sections: &mut Sections, slot: i32) {
        if let Some(mesh) = sections[slot].mesh.clone() {
            self.give_back(g, sections, slot, &mesh);
        }
        if let Some((offset, count)) = sections[slot].order.take() {
            self.indices.free(g, offset, count);
        }
        sections[slot].on_card = false;
    }

    /// Sets the order in which a section's see-through faces are drawn.
    pub unsafe fn set_order(&mut self, g: &mut Gpu, sections: &mut Sections, slot: i32, order: &[i32], camera: [f64; 3]) {
        let section = &mut sections[slot];
        section.sorted_from = Some(camera);
        let indices: Vec<u32> = order.iter().flat_map(|&o| [0, 1, 2, 0, 2, 3].map(|c| o as u32 * 4 + c)).collect();
        let offset = self.indices.allocate(g, indices.len() as i64, i64::MAX);
        if let Some((old, count)) = section.order.take() {
            self.indices.free(g, old, count);
        }
        if let Some(offset) = offset {
            self.indices.upload(g, offset, &indices);
            section.order = Some((offset, indices.len() as i64));
        }
    }

    /// Forgets a section's mesh, on the card and in memory.
    pub unsafe fn release(&mut self, g: &mut Gpu, sections: &mut Sections, slot: i32) {
        if sections[slot].mesh.is_some() && !sections[slot].on_card {
            self.only_in_memory -= 1;
        }
        self.drop_from_card(g, sections, slot);
        sections[slot].mesh = None;
        sections[slot].sorted_from = None;
    }
}

/// Whether the see-through faces should be put in order again, now that the camera is here.
pub fn needs_sort(sections: &Sections, slot: i32, view: &View) -> bool {
    let s = &sections[slot];
    let Some(mesh) = s.mesh.as_ref().filter(|m| s.on_card && !m.faces[TRANSLUCENT].is_empty() && !m.flat_translucent) else {
        return false;
    };
    let Some(from) = s.sorted_from else { return !mesh.centroids.is_empty() };
    let away = view.away_sq(s.at);
    let allowed = if away < 24.0 * 24.0 {
        1.0
    } else if away < 48.0 * 48.0 {
        16.0
    } else {
        64.0
    };
    super::place::distance_sq(view.camera, from) >= allowed
}

/// Plain vertices get room for a hilly world at the current view distance: a bigger buffer later would hold up a frame.
fn first_plain_units(kind: usize, budget: i64, distance: i32) -> i64 {
    let (units, per_column, tenths) = match kind {
        0 => (FIRST_SOLID_UNITS, SOLID_PER_COLUMN, 6),
        FREE_CUTOUT => (FIRST_UNITS, PLANTS_PER_COLUMN, 1),
        _ => return FIRST_UNITS,
    };
    let across = 2 * distance as i64 + 1;
    let share = budget * tenths / 10 / vertex_unit_bytes(kind);
    units.max((across * across * per_column).min(MOST_FIRST_UNITS).min(share))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn first_sizes_fit_the_view_and_the_budget() {
        let plenty = 1 << 30;
        assert_eq!(first_plain_units(0, plenty, 8), 17 * 17 * 3400);
        assert_eq!(first_plain_units(0, plenty, 32), MOST_FIRST_UNITS);
        assert_eq!(first_plain_units(0, 32 << 20, 32), FIRST_SOLID_UNITS);
        assert_eq!(first_plain_units(1, plenty, 32), FIRST_UNITS);
    }

    #[test]
    fn sorts_again_sooner_the_nearer_it_is() {
        let mut sections = Sections::default();
        let mut mesh = BuiltMesh { centroids: vec![0.0; 3], ..BuiltMesh::default() };
        mesh.faces[TRANSLUCENT] = vec![0; 16];
        let mesh = Arc::new(mesh);
        for x in [0, 10] {
            let slot = sections.add([x, 0, 0]);
            sections[slot].mesh = Some(mesh.clone());
            sections[slot].on_card = true;
            assert!(needs_sort(&sections, slot, &View::new([8.0; 3], 8)));
            sections[slot].sorted_from = Some([8.0; 3]);
        }
        let moved = View::new([10.0, 8.0, 8.0], 8);
        assert!(needs_sort(&sections, 0, &moved));
        assert!(!needs_sort(&sections, 1, &moved));
    }
}
