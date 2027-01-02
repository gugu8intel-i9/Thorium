//! Chunk mesh builder: a line-by-line port of MeshKernel.java (checked against it at load time).

use crate::kernels::{greedy_merge_with, jround, MERGE_FACES};
use std::sync::atomic::Ordering;
use std::collections::HashMap;

const DX: [i32; 6] = [0, 0, 0, 0, -1, 1];
const DY: [i32; 6] = [-1, 1, 0, 0, 0, 0];
const DZ: [i32; 6] = [0, 0, -1, 1, 0, 0];
const U: [[i32; 3]; 6] = [[1, 0, 0], [0, 0, 1], [0, 1, 0], [1, 0, 0], [0, 0, 1], [0, 1, 0]];
const V: [[i32; 3]; 6] = [[0, 0, 1], [1, 0, 0], [1, 0, 0], [0, 1, 0], [0, 1, 0], [0, 0, 1]];
pub const AO_BRIGHTNESS: [f32; 4] = [0.45, 0.6, 0.8, 1.0];

#[inline]
fn axis(dir: usize) -> usize {
    if dir < 2 {
        1
    } else if dir < 4 {
        2
    } else {
        0
    }
}

#[inline]
fn positive(dir: usize) -> bool {
    dir & 1 == 1
}

#[inline]
fn gidx(x: i32, y: i32, z: i32) -> usize {
    ((y * 18 + z) * 18 + x) as usize
}

#[inline]
fn fbits(i: i32) -> f32 {
    f32::from_bits(i as u32)
}

fn axis_of(v: &[i32; 3]) -> usize {
    if v[0] != 0 {
        0
    } else if v[1] != 0 {
        1
    } else {
        2
    }
}

pub fn encode_position(p: f32) -> i32 {
    (jround((p + 8.0) * 2048.0) as i64).clamp(0, 65535) as i32
}

pub fn encode_unorm(v: f32) -> i32 {
    (jround(v * 65535.0) as i64).clamp(0, 65535) as i32
}

fn grid_header(x: i32, y: i32, z: i32, dir: i32, w: i32, h: i32, t: i32, flip: bool) -> i32 {
    x | y << 4 | z << 8 | dir << 12 | (w - 1) << 15 | (h - 1) << 19 | t << 23 | if flip { 1 << 26 } else { 0 }
}

fn ao_level(s1: bool, s2: bool, c: bool) -> i32 {
    if s1 && s2 {
        0
    } else {
        3 - (s1 as i32 + s2 as i32 + c as i32)
    }
}

fn corner_light(center: i32, side1: i32, side2: i32, corner: i32, s1: bool, s2: bool, cs: bool) -> i32 {
    let mut block = center & 15;
    let mut sky = center >> 4 & 15;
    let mut count = 1;
    if !s1 {
        block += side1 & 15;
        sky += side1 >> 4 & 15;
        count += 1;
    }
    if !s2 {
        block += side2 & 15;
        sky += side2 >> 4 & 15;
        count += 1;
    }
    if !cs && (!s1 || !s2) {
        block += corner & 15;
        sky += corner >> 4 & 15;
        count += 1;
    }
    let b = (block * 16 + count / 2) / count;
    let s = (sky * 16 + count / 2) / count;
    b.min(240) | s.min(240) << 8
}

fn flat_light(cell: i32) -> i32 {
    (cell & 15) * 16 | ((cell >> 4 & 15) * 16) << 8
}

fn with_emission(scaled: i32, emission: i32) -> i32 {
    if emission <= 0 {
        return scaled;
    }
    let block = (scaled & 0xFF).max(emission * 16);
    let sky = scaled >> 8 & 0xFF;
    block.min(240) | sky << 8
}

fn shade_color(argb: i32, factor: f32) -> i32 {
    let a = (argb as u32 >> 24) as i32;
    let r = 255.min(jround((argb >> 16 & 0xFF) as f32 * factor));
    let g = 255.min(jround((argb >> 8 & 0xFF) as f32 * factor));
    let b = 255.min(jround((argb & 0xFF) as f32 * factor));
    a << 24 | r << 16 | g << 8 | b
}

fn sided(color: i32, double_sided: bool) -> i32 {
    if double_sided {
        color & 0xFFFFFF | -33554432
    } else {
        color
    }
}

/// Far chunks: tints rounded to steps of 8 so neighbouring grass and leaves share a material and merge.
fn round_tint(argb: i32) -> i32 {
    let ch = |shift: i32| (((argb >> shift) & 0xFF) + 4).min(255) & 0xF8;
    (argb as u32 & 0xFF00_0000) as i32 | ch(16) << 16 | ch(8) << 8 | ch(0)
}

fn clamp_pad(v: i32) -> i32 {
    if v < 0 {
        0
    } else {
        v.min(17)
    }
}

pub struct Inputs<'a> {
    pub cells: &'a [i32],
    pub quads: &'a [i32],
    pub flags: &'a [i32],
    pub light: &'a [u8],
    pub shade: &'a [f32],
    pub fluids: &'a [i32],
    pub group: &'a [i32],
    pub height: &'a [f32],
}

pub struct Kernel {
    pub grid: [Vec<i32>; 12],
    pub free: [Vec<i32>; 3],
    pub centroids: Vec<f32>,
    keys: Vec<i64>, // 12 x 4096
    touched: [u32; 12],
    palette: HashMap<i64, i32>,
    palette_out: Vec<i32>,
    corner_light: [i32; 4],
    corner_ao: [i32; 4],
    vx: [f32; 4],
    vy: [f32; 4],
    vz: [f32; 4],
    pub merge_input: i32,
    pub merge_output: i32,
    /// Simple far mesh: flat shading per face, tints rounded, faces always merged.
    lod: bool,
}

impl Kernel {
    pub fn new() -> Self {
        Kernel {
            grid: Default::default(),
            free: Default::default(),
            centroids: Vec::new(),
            keys: vec![0; 12 * 4096],
            touched: [0; 12],
            palette: HashMap::new(),
            palette_out: Vec::new(),
            corner_light: [0; 4],
            corner_ao: [0; 4],
            vx: [0.0; 4],
            vy: [0.0; 4],
            vz: [0.0; 4],
            merge_input: 0,
            merge_output: 0,
            lod: false,
        }
    }

    /// Returns the ints written, or -1 if `out` is too small.
    pub fn run(&mut self, inp: &Inputs, cell_count: usize, fluid_count: usize, out: &mut [i32], lod: bool) -> i32 {
        self.lod = lod;
        for g in self.grid.iter_mut() {
            g.clear();
        }
        for f in self.free.iter_mut() {
            f.clear();
        }
        self.centroids.clear();
        self.palette.clear();
        self.palette_out.clear();
        self.merge_input = 0;
        self.merge_output = 0;

        for c in 0..cell_count {
            let co = c * 16;
            let index = inp.cells[co];
            let px = index % 18;
            let pz = index / 18 % 18;
            let py = index / 324;
            let visible = inp.cells[co + 1];
            let first = inp.cells[co + 2] as usize;
            let count = inp.cells[co + 3] as usize;
            for q in first..first + count {
                let cull = inp.quads[q * 32];
                if cull == 6 || (visible >> cull) & 1 != 0 {
                    self.emit_quad(inp, co, q * 32, px, py, pz);
                }
            }
        }
        for f in 0..fluid_count {
            self.fluid(inp, f * 24);
        }
        self.flush_greedy();
        self.write(out)
    }

    fn cell_height(inp: &Inputs, fluid: i32, px: i32, py: i32, pz: i32) -> f32 {
        if px >= 0 && pz >= 0 && px < 18 && pz < 18 {
            let i = gidx(px, py, pz);
            if inp.group[i] == fluid {
                if py + 1 < 18 && inp.group[gidx(px, py + 1, pz)] == fluid {
                    1.0
                } else {
                    inp.height[i]
                }
            } else if inp.flags[i] & 2 != 0 {
                f32::NAN
            } else {
                0.0
            }
        } else {
            f32::NAN
        }
    }

    fn corner_height(inp: &Inputs, fluid: i32, px: i32, py: i32, pz: i32, dx: i32, dz: i32, own: f32) -> f32 {
        let mut sum = 0.0f32;
        let mut count = 0i32;
        for a in 0..2 {
            for b in 0..2 {
                let x = px + if a == 0 { 0 } else { dx };
                let z = pz + if b == 0 { 0 } else { dz };
                let h = Self::cell_height(inp, fluid, x, py, z);
                if h >= 1.0 {
                    return 1.0;
                }
                if !h.is_nan() {
                    let weight = if h >= 0.8 { 10.0f32 } else { 1.0 };
                    sum += h * weight;
                    count += weight as i32;
                }
            }
        }
        if count == 0 {
            own
        } else {
            sum / count as f32
        }
    }

    fn fluid(&mut self, inp: &Inputs, o: usize) {
        let r = inp.fluids;
        let index = r[o];
        let px = index % 18;
        let pz = index / 18 % 18;
        let py = index / 324;
        let layer = r[o + 1] as usize;
        let tint = r[o + 2];
        let fluid = r[o + 3];
        let own = fbits(r[o + 4]);
        let double_sided = layer == 2;
        let own_light = inp.light[index as usize] as i32;
        let above_light = inp.light[gidx(px, py + 1, pz)] as i32;
        let lit = flat_light((own_light & 15).max(above_light & 15) | (own_light >> 4).max(above_light >> 4) << 4);
        let fluid_above = inp.group[gidx(px, py + 1, pz)] == fluid;
        let ch = |dx, dz| {
            if fluid_above {
                1.0
            } else {
                Self::corner_height(inp, fluid, px, py, pz, dx, dz, own)
            }
        };
        let h00 = ch(-1, -1);
        let h10 = ch(1, -1);
        let h11 = ch(1, 1);
        let h01 = ch(-1, 1);
        let x = (px - 1) as f32;
        let y = (py - 1) as f32;
        let z = (pz - 1) as f32;
        let su0 = fbits(r[o + 5]);
        let sv0 = fbits(r[o + 6]);
        let su1 = fbits(r[o + 7]);
        let sv1 = fbits(r[o + 8]);
        let fu0 = fbits(r[o + 9]);
        let fv0 = fbits(r[o + 10]);
        let fu1 = fbits(r[o + 11]);
        let fv1 = fbits(r[o + 12]);
        if r[o + 21] != 0 {
            let color = sided(shade_color(tint, inp.shade[1]), double_sided);
            let cx = [0.0, 0.0, 1.0, 1.0];
            let cz = [0.0, 1.0, 1.0, 0.0];
            let chh = [h00, h01, h11, h10];
            let mut cu = [0.0f32; 4];
            let mut cv = [0.0f32; 4];
            for k in 0..4 {
                cu[k] = fbits(r[o + 13 + k * 2]);
                cv[k] = fbits(r[o + 14 + k * 2]);
            }
            self.fluid_quad(layer, x, y, z, &cx, &chh, &cz, &cu, &cv, lit, color);
        }
        let below = gidx(px, py - 1, pz);
        if inp.group[below] != fluid && inp.flags[below] & 2 == 0 {
            let color = sided(shade_color(tint, inp.shade[0]), double_sided);
            let cx = [0.0, 1.0, 1.0, 0.0];
            let cy = [0.001f32; 4];
            let cz = [0.0, 0.0, 1.0, 1.0];
            let cu = [su0, su1, su1, su0];
            let cv = [sv0, sv0, sv1, sv1];
            self.fluid_quad(layer, x, y, z, &cx, &cy, &cz, &cu, &cv, lit, color);
        }
        let sides: [[f32; 6]; 4] = [
            [0.0, 0.0, 1.0, 0.0, h00, h10],
            [1.0, 1.0, 0.0, 1.0, h11, h01],
            [0.0, 1.0, 0.0, 0.0, h01, h00],
            [1.0, 0.0, 1.0, 1.0, h10, h11],
        ];
        let dirs = [2usize, 3, 4, 5];
        for side in 0..4 {
            let d = dirs[side];
            let n = gidx(px + DX[d], py, pz + DZ[d]);
            if inp.group[n] != fluid && inp.flags[n] & 2 == 0 {
                let f = sides[side];
                let ha = f[4];
                let hb = f[5];
                let color = sided(shade_color(tint, inp.shade[d]), double_sided);
                let cx = [f[0], f[2], f[2], f[0]];
                let cz = [f[1], f[3], f[3], f[1]];
                let cy = [ha, hb, 0.0, 0.0];
                let du = fu1 - fu0;
                let dv = fv1 - fv0;
                let cu = [fu0 + du * 0.0, fu0 + du * 0.5, fu0 + du * 0.5, fu0 + du * 0.0];
                let cv = [
                    fv0 + dv * ((1.0 - ha) * 0.5),
                    fv0 + dv * ((1.0 - hb) * 0.5),
                    fv0 + dv * 0.5,
                    fv0 + dv * 0.5,
                ];
                self.fluid_quad(layer, x, y, z, &cx, &cy, &cz, &cu, &cv, lit, color);
            }
        }
    }

    fn fluid_quad(
        &mut self,
        layer: usize,
        x: f32,
        y: f32,
        z: f32,
        cx: &[f32; 4],
        cy: &[f32; 4],
        cz: &[f32; 4],
        cu: &[f32; 4],
        cv: &[f32; 4],
        light: i32,
        color: i32,
    ) {
        let mut sx = 0.0f32;
        let mut sy = 0.0f32;
        let mut sz = 0.0f32;
        let out = &mut self.free[layer];
        for k in 0..4 {
            out.push(encode_position(x + cx[k]) | encode_position(y + cy[k]) << 16);
            out.push(encode_position(z + cz[k]) | light << 16);
            out.push(color);
            out.push(encode_unorm(cu[k]) | encode_unorm(cv[k]) << 16);
            sx += cx[k];
            sy += cy[k];
            sz += cz[k];
        }
        if layer == 2 {
            self.centroids.push(x + sx * 0.25);
            self.centroids.push(y + sy * 0.25);
            self.centroids.push(z + sz * 0.25);
        }
    }

    fn emit_quad(&mut self, inp: &Inputs, co: usize, qo: usize, px: i32, py: i32, pz: i32) {
        let cells = inp.cells;
        let quads = inp.quads;
        let dir = quads[qo + 1] as usize;
        let layer = if cells[co + 4] & 1 != 0 { 0 } else { quads[qo + 2] as usize };
        let qf = quads[qo + 3];
        let ax = axis(dir);
        let ofx = fbits(cells[co + 5]);
        let ofy = fbits(cells[co + 6]);
        let ofz = fbits(cells[co + 7]);
        for k in 0..4 {
            self.vx[k] = fbits(quads[qo + 9 + k * 3]) + ofx;
            self.vy[k] = fbits(quads[qo + 10 + k * 3]) + ofy;
            self.vz[k] = fbits(quads[qo + 11 + k * 3]) + ofz;
        }
        let aligned = qf & 1 != 0;
        let plane = fbits(quads[qo + 8]) + if ax == 0 { ofx } else if ax == 1 { ofy } else { ofz };
        let boundary = if positive(dir) { 1.0 } else { 0.0 };
        let on_boundary = aligned && (plane - boundary).abs() < 1.0e-4;
        let tint = if qf & 8 != 0 { cells[co + 8 + quads[qo + 4] as usize] } else { -1 };
        let face_shade = if qf & 4 != 0 { inp.shade[dir] } else { 1.0 };
        let emission = quads[qo + 7];
        let (mut cx, mut cy, mut cz) = (px, py, pz);
        if on_boundary {
            cx = px + DX[dir];
            cy = py + DY[dir];
            cz = pz + DZ[dir];
        }
        if aligned {
            self.corner_lighting(inp, dir, cx, cy, cz, qf & 2 != 0);
        } else {
            let flat = flat_light(inp.light[gidx(px, py, pz)] as i32);
            self.corner_light = [flat; 4];
            self.corner_ao = [3; 4];
        }
        if emission > 0 {
            for c in 0..4 {
                self.corner_light[c] = with_emission(self.corner_light[c], emission);
            }
        }
        let transform = quads[qo + 6];
        if on_boundary && layer != 2 && ofx == 0.0 && ofy == 0.0 && ofz == 0.0 && transform >= 0 {
            self.grid(dir, layer, px, py, pz, transform, quads[qo + 5], shade_color(tint, face_shade));
        } else {
            self.emit_free(quads, qo, dir, layer, px, py, pz, tint, face_shade, aligned);
        }
    }

    fn material(&mut self, sprite: i32, color: i32) -> i32 {
        let key = (sprite as i64) << 24 | (color & 0xFFFFFF) as i64;
        if let Some(&id) = self.palette.get(&key) {
            return id;
        }
        let id = self.palette.len() as i32;
        self.palette.insert(key, id);
        self.palette_out.push(sprite);
        self.palette_out.push(color & 0xFFFFFF);
        id
    }

    fn grid(&mut self, dir: usize, layer: usize, px: i32, py: i32, pz: i32, transform: i32, sprite: i32, color: i32) {
        let ua = axis_of(&U[dir]);
        let va = axis_of(&V[dir]);
        let (bx, by, bz) = (px - 1, py - 1, pz - 1);
        if self.lod {
            self.average_corners();
        }
        let light0 = self.corner_light[0];
        let ao0 = self.corner_ao[0];
        let mut uniform = true;
        for c in 1..4 {
            if self.corner_light[c] != light0 || self.corner_ao[c] != ao0 {
                uniform = false;
                break;
            }
        }
        let color = if self.lod { round_tint(color) } else { color };
        let material = self.material(sprite, color);
        let slot = layer * 6 + dir;
        let pick = |a: usize| if a == 0 { bx } else if a == 1 { by } else { bz };
        if uniform {
            let key = i64::MIN | (material as i64) << 21 | (transform as i64) << 18 | (ao0 as i64) << 16 | light0 as i64;
            let slice = pick(axis(dir));
            let u = pick(ua);
            let v = pick(va);
            self.keys[slot * 4096 + (slice * 256 + u + v * 16) as usize] = key;
            self.merge_input += 1;
            self.touched[slot] |= 1 << slice;
        } else {
            let a = self.corner_ao;
            let flip = a[0] + a[2] < a[1] + a[3];
            let l = self.corner_light;
            let out = &mut self.grid[slot];
            out.push(grid_header(bx, by, bz, dir as i32, 1, 1, transform, flip));
            out.push(material | a[0] << 24 | a[1] << 26 | a[2] << 28 | a[3] << 30);
            out.push(l[0] | l[1] << 16);
            out.push(l[2] | l[3] << 16);
        }
    }

    fn corner_lighting(&mut self, inp: &Inputs, dir: usize, cx: i32, cy: i32, cz: i32, ao: bool) {
        let cx = clamp_pad(cx);
        let cy = clamp_pad(cy);
        let cz = clamp_pad(cz);
        let center = inp.light[gidx(cx, cy, cz)] as i32;
        if !ao {
            let flat = flat_light(center);
            self.corner_light = [flat; 4];
            self.corner_ao = [3; 4];
            return;
        }
        let u = U[dir];
        let v = V[dir];
        for c in 0..4 {
            let su = if c != 1 && c != 2 { -1 } else { 1 };
            let sv = if c >= 2 { 1 } else { -1 };
            let s1 = gidx(clamp_pad(cx + u[0] * su), clamp_pad(cy + u[1] * su), clamp_pad(cz + u[2] * su));
            let s2 = gidx(clamp_pad(cx + v[0] * sv), clamp_pad(cy + v[1] * sv), clamp_pad(cz + v[2] * sv));
            let cc = gidx(
                clamp_pad(cx + u[0] * su + v[0] * sv),
                clamp_pad(cy + u[1] * su + v[1] * sv),
                clamp_pad(cz + u[2] * su + v[2] * sv),
            );
            let (f1, f2, fc) = (inp.flags[s1], inp.flags[s2], inp.flags[cc]);
            self.corner_ao[c] = ao_level(f1 & 64 != 0, f2 & 64 != 0, fc & 64 != 0);
            self.corner_light[c] = corner_light(
                center,
                inp.light[s1] as i32,
                inp.light[s2] as i32,
                inp.light[cc] as i32,
                f1 & 2 != 0,
                f2 & 2 != 0,
                fc & 2 != 0,
            );
        }
    }

    /// Far chunks: the four corners' light and shading averaged over the face, so neighbouring faces can merge while
    /// tree tops and slopes stay as dark as they are up close.
    fn average_corners(&mut self) {
        let block: i32 = self.corner_light.iter().map(|l| l & 0xFF).sum();
        let sky: i32 = self.corner_light.iter().map(|l| l >> 8 & 0xFF).sum();
        let step = |sum: i32| ((sum + 16) / 32 * 8).min(240);
        self.corner_light = [step(block) | step(sky) << 8; 4];
        let mean = self.corner_ao.iter().map(|&a| AO_BRIGHTNESS[a as usize]).sum::<f32>() * 0.25;
        let near = (0..4).min_by(|&a, &b| (AO_BRIGHTNESS[a] - mean).abs().total_cmp(&(AO_BRIGHTNESS[b] - mean).abs()));
        self.corner_ao = [near.unwrap_or(3) as i32; 4];
    }

    fn component(&self, k: usize, a: usize) -> f32 {
        if a == 0 {
            self.vx[k]
        } else if a == 1 {
            self.vy[k]
        } else {
            self.vz[k]
        }
    }

    fn emit_free(
        &mut self,
        quads: &[i32],
        qo: usize,
        dir: usize,
        layer: usize,
        px: i32,
        py: i32,
        pz: i32,
        tint: i32,
        shade: f32,
        aligned: bool,
    ) {
        let ua = axis_of(&U[dir]);
        let va = axis_of(&V[dir]);
        let sx = (px - 1) as f32;
        let sy = (py - 1) as f32;
        let sz = (pz - 1) as f32;
        for k in 0..4 {
            let light;
            let brightness;
            if aligned {
                let fu = self.component(k, ua).clamp(0.0, 1.0);
                let fv = self.component(k, va).clamp(0.0, 1.0);
                let w0 = (1.0 - fu) * (1.0 - fv);
                let w1 = fu * (1.0 - fv);
                let w2 = fu * fv;
                let w3 = (1.0 - fu) * fv;
                let cl = self.corner_light;
                let block = w0 * (cl[0] & 0xFF) as f32
                    + w1 * (cl[1] & 0xFF) as f32
                    + w2 * (cl[2] & 0xFF) as f32
                    + w3 * (cl[3] & 0xFF) as f32;
                let sky = w0 * (cl[0] >> 8) as f32
                    + w1 * (cl[1] >> 8) as f32
                    + w2 * (cl[2] >> 8) as f32
                    + w3 * (cl[3] >> 8) as f32;
                light = jround(block) | jround(sky) << 8;
                let a = self.corner_ao;
                brightness = w0 * AO_BRIGHTNESS[a[0] as usize]
                    + w1 * AO_BRIGHTNESS[a[1] as usize]
                    + w2 * AO_BRIGHTNESS[a[2] as usize]
                    + w3 * AO_BRIGHTNESS[a[3] as usize];
            } else {
                light = self.corner_light[0];
                brightness = 1.0;
            }
            let u = fbits(quads[qo + 21 + k * 2]);
            let v = fbits(quads[qo + 22 + k * 2]);
            let (vx, vy, vz) = (self.vx[k], self.vy[k], self.vz[k]);
            let out = &mut self.free[layer];
            out.push(encode_position(sx + vx) | encode_position(sy + vy) << 16);
            out.push(encode_position(sz + vz) | light << 16);
            out.push(shade_color(tint, shade * brightness));
            out.push(encode_unorm(u) | encode_unorm(v) << 16);
        }
        if layer == 2 {
            self.centroids.push(sx + (self.vx[0] + self.vx[1] + self.vx[2] + self.vx[3]) * 0.25);
            self.centroids.push(sy + (self.vy[0] + self.vy[1] + self.vy[2] + self.vy[3]) * 0.25);
            self.centroids.push(sz + (self.vz[0] + self.vz[1] + self.vz[2] + self.vz[3]) * 0.25);
        }
    }

    fn flush_greedy(&mut self) {
        let mut slice_keys = [0i64; 256];
        for layer in 0..2 {
            for dir in 0..6 {
                let slot = layer * 6 + dir;
                let mut touched = self.touched[slot];
                if touched == 0 {
                    continue;
                }
                self.touched[slot] = 0;
                let ua = U[dir];
                let va = V[dir];
                let ax = axis(dir);
                while touched != 0 {
                    let slice = touched.trailing_zeros() as i32;
                    touched &= touched - 1;
                    let base = slot * 4096 + slice as usize * 256;
                    slice_keys.copy_from_slice(&self.keys[base..base + 256]);
                    self.keys[base..base + 256].fill(0);
                    let out = &mut self.grid[slot];
                    let mut produced = 0;
                    let merge = self.lod || MERGE_FACES.load(Ordering::Relaxed);
                    greedy_merge_with(&slice_keys, merge, |u, v, w, h, cell| {
                        let key = slice_keys[cell];
                        let x = if ax == 0 { slice } else { ua[0] * u + va[0] * v };
                        let y = if ax == 1 { slice } else { ua[1] * u + va[1] * v };
                        let z = if ax == 2 { slice } else { ua[2] * u + va[2] * v };
                        let light = (key & 0xFFFF) as i32;
                        let ao = (key >> 16 & 3) as i32;
                        let transform = (key >> 18 & 7) as i32;
                        let material = (key >> 21 & 0xFFFFFF) as i32;
                        produced += 1;
                        out.push(grid_header(x, y, z, dir as i32, w, h, transform, false));
                        out.push(material | (ao * 85) << 24);
                        out.push(light | light << 16);
                        out.push(light | light << 16);
                    });
                    self.merge_output += produced;
                }
            }
        }
    }

    fn write(&self, out: &mut [i32]) -> i32 {
        let total = 20
            + self.grid.iter().map(|g| g.len()).sum::<usize>()
            + self.free.iter().map(|f| f.len()).sum::<usize>()
            + self.centroids.len()
            + self.palette_out.len();
        if total > out.len() {
            return -1;
        }
        let mut p = 20usize;
        for i in 0..12 {
            out[i] = self.grid[i].len() as i32;
            out[p..p + self.grid[i].len()].copy_from_slice(&self.grid[i]);
            p += self.grid[i].len();
        }
        for i in 0..3 {
            out[12 + i] = self.free[i].len() as i32;
            out[p..p + self.free[i].len()].copy_from_slice(&self.free[i]);
            p += self.free[i].len();
        }
        out[15] = self.centroids.len() as i32;
        for c in &self.centroids {
            out[p] = c.to_bits() as i32;
            p += 1;
        }
        out[16] = (self.palette_out.len() / 2) as i32;
        out[p..p + self.palette_out.len()].copy_from_slice(&self.palette_out);
        p += self.palette_out.len();
        out[17] = self.merge_input;
        out[18] = self.merge_output;
        out[19] = p as i32;
        p as i32
    }
}
