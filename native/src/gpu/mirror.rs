//! Tier C: quads turned into plain 32-byte vertices (see VertexMirror.java and attr.vsh).
//! Vertex: uvec4 (x | y << 16, z | light << 16, ARGB, u | v << 16) + ivec4 (section origin, fade start).
//! Grid quad q becomes vertices 4q..4q+3; free texel t becomes vertex t.

const UAX: [[f32; 3]; 6] = [[1., 0., 0.], [0., 0., 1.], [0., 1., 0.], [1., 0., 0.], [0., 0., 1.], [0., 1., 0.]];
const VAX: [[f32; 3]; 6] = [[0., 0., 1.], [1., 0., 0.], [1., 0., 0.], [0., 1., 0.], [0., 1., 0.], [0., 0., 1.]];
const NAX: [[f32; 3]; 6] = [[0., 1., 0.], [0., 1., 0.], [0., 0., 1.], [0., 0., 1.], [1., 0., 0.], [1., 0., 0.]];
const AO: [f32; 4] = [0.45, 0.6, 0.8, 1.0];

fn canonical(dir: usize, p: [f32; 3]) -> [f32; 2] {
    match dir {
        0 => [p[0], 1.0 - p[2]],
        1 => [p[0], p[2]],
        2 => [1.0 - p[0], 1.0 - p[1]],
        3 => [p[0], 1.0 - p[1]],
        4 => [p[2], 1.0 - p[1]],
        _ => [1.0 - p[2], 1.0 - p[1]],
    }
}

fn sprite_transform(t: u32, f: [f32; 2]) -> [f32; 2] {
    match t {
        0 => f,
        1 => [f[1], 1.0 - f[0]],
        2 => [1.0 - f[0], 1.0 - f[1]],
        3 => [1.0 - f[1], f[0]],
        4 => [1.0 - f[0], f[1]],
        5 => [f[1], f[0]],
        6 => [f[0], 1.0 - f[1]],
        _ => [1.0 - f[1], 1.0 - f[0]],
    }
}

fn unorm16(v: f32) -> u32 {
    (v * 65535.0 + 0.5).clamp(0.0, 65535.0) as u32
}

fn byte(v: f32) -> u32 {
    (v * 255.0 + 0.5).clamp(0.0, 255.0) as u32
}

#[allow(dead_code)]
fn pos16(v: f32) -> u32 {
    ((v + 8.0) * 2048.0 + 0.5).clamp(0.0, 65535.0) as u32
}

/// A section's origin (whole sections: x and z 22 bits, y 10) and fade start. Unpacked in ATTR_GRID_VSH.
fn pack_section(origin: [i32; 4]) -> [u32; 3] {
    let part = |v: i32, bits: u32| ((v >> 4) as u32) & ((1 << bits) - 1);
    [part(origin[0], 22) | part(origin[1], 10) << 22, part(origin[2], 22), origin[3] as u32]
}

/// `src`: the kind's packed data (16-byte texels). `units`: grid quads, or free halves (2 texels each).
pub fn convert(kind: i32, src: &[u32], units: usize, origin: [i32; 4], materials: &[f32], out: &mut Vec<u32>) {
    let section = [origin[0] as u32, origin[1] as u32, origin[2] as u32, origin[3] as u32];
    if kind >= 2 {
        let texels = units * 2;
        out.reserve(texels * 8);
        for t in 0..texels {
            out.extend_from_slice(&src[t * 4..t * 4 + 4]);
            out.extend_from_slice(&section);
        }
        return;
    }
    // Block faces, 32 bytes per corner: x | y << 5 | z << 10 (whole blocks in the section) | light << 16, ARGB,
    // face position (two signed bytes, repeats the texture across merged faces) | transform << 16,
    // sprite min (u16 u16), section origin + fade start (pack_section), sprite max (u16 u16).
    let section = pack_section(origin);
    out.reserve(units * 32);
    for q in 0..units {
        let a = &src[q * 4..q * 4 + 4];
        let h = a[0];
        if (h >> 27) & 1 != 0 {
            out.extend(std::iter::repeat(0).take(32));
            continue;
        }
        let block = [(h & 15) as i32, ((h >> 4) & 15) as i32, ((h >> 8) & 15) as i32];
        let dir = ((h >> 12) & 7).min(5) as usize;
        let w = (((h >> 15) & 15) + 1) as i32;
        let hh = (((h >> 19) & 15) + 1) as i32;
        let transform = (h >> 23) & 7;
        let flip = (h >> 26) & 1 != 0;
        let m = (a[1] & 0xFFFFFF) as usize * 8;
        let (rect, rgb) = if m + 8 <= materials.len() {
            ([materials[m], materials[m + 1], materials[m + 2], materials[m + 3]], [materials[m + 4], materials[m + 5], materials[m + 6]])
        } else {
            ([0.0; 4], [1.0; 3])
        };
        let sprite_min = unorm16(rect[0]) | unorm16(rect[1]) << 16;
        let sprite_max = unorm16(rect[2]) | unorm16(rect[3]) << 16;
        for k in 0..4u32 {
            let corner = if flip { (k + 1) & 3 } else { k };
            let cu = if corner == 1 || corner == 2 { w } else { 0 };
            let cv = if corner >= 2 { hh } else { 0 };
            let mut local = [0i32; 3];
            for i in 0..3 {
                local[i] = block[i] + (dir & 1) as i32 * NAX[dir][i] as i32 + UAX[dir][i] as i32 * cu + VAX[dir][i] as i32 * cv;
            }
            let pair = if corner < 2 { a[2] } else { a[3] };
            let light = if corner & 1 == 0 { pair & 0xFFFF } else { pair >> 16 };
            let ao = AO[((a[1] >> (24 + 2 * corner)) & 3) as usize];
            let color = 0xFF00_0000 | byte(rgb[0] * ao) << 16 | byte(rgb[1] * ao) << 8 | byte(rgb[2] * ao);
            let f = canonical(dir, [(local[0] - block[0]) as f32, (local[1] - block[1]) as f32, (local[2] - block[2]) as f32]);
            // The sprite's rotation is applied here, once, instead of in the shader for every corner.
            let st = sprite_transform(transform, f);
            let (fu, fv) = (st[0].round() as i32, st[1].round() as i32);
            out.push(local[0] as u32 | (local[1] as u32) << 5 | (local[2] as u32) << 10 | light << 16);
            out.push(color);
            out.push((fu as u8) as u32 | ((fv as u8) as u32) << 8 | transform << 16);
            out.push(sprite_min);
            out.extend_from_slice(&section);
            out.push(sprite_max);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn section_origin_survives_packing() {
        for o in [[0, 0, 0, 7], [-16, -64, 16, -1], [29_999_984, 2016, -30_000_000, 5], [-30_000_000, -2032, 29_999_984, 0]] {
            let p = pack_section(o).map(|v| v as i32);
            // The same steps as the shader.
            assert_eq!([(p[0] << 10) >> 6, (p[0] >> 22) << 4, (p[1] << 10) >> 6, p[2]], o);
        }
    }
}
