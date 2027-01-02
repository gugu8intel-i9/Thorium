//! Tier C: quads turned into plain vertices, which every graphics card reads quickly: 16 bytes for the corner of a
//! block face (see convert) and 24 for other corners.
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

fn byte(v: f32) -> u32 {
    (v * 255.0 + 0.5).clamp(0.0, 255.0) as u32
}

/// Where a section is: x and z modulo 128 sections (the shader takes the one nearest the camera), y as it is.
fn pack_section(origin: [i32; 4]) -> u32 {
    let part = |v: i32, bits: u32| ((v >> 4) as u32) & ((1 << bits) - 1);
    part(origin[0], 7) | part(origin[2], 7) << 7 | part(origin[1], 8) << 14
}

/// `src`: the kind's packed data (16-byte texels). `units`: grid quads, or free halves (2 texels each).
pub fn convert(kind: i32, src: &[u32], units: usize, origin: [i32; 4], materials: &[f32], out: &mut Vec<u32>) {
    let section = pack_section(origin);
    if kind >= 2 {
        let texels = units * 2;
        out.reserve(texels * 6);
        for t in 0..texels {
            out.extend_from_slice(&src[t * 4..t * 4 + 4]);
            out.extend_from_slice(&[section, origin[3] as u32]);
        }
        return;
    }
    // Block faces, 16 bytes per corner:
    //   x | y << 5 | z << 10 (whole blocks in the section) | light << 15
    //   RGB | u << 24 (face position in blocks, six signed bits; repeats the texture across merged faces)
    //   section | v << 22 | low 4 bits of the fade start << 28
    //   tile | the next 20 bits of the fade start (in 16 ms) << 12
    let fade = (origin[3] as u32) >> 4;
    out.reserve(units * 16);
    for q in 0..units {
        let a = &src[q * 4..q * 4 + 4];
        let h = a[0];
        if (h >> 27) & 1 != 0 {
            out.extend(std::iter::repeat(0).take(16));
            continue;
        }
        let block = [(h & 15) as i32, ((h >> 4) & 15) as i32, ((h >> 8) & 15) as i32];
        let dir = ((h >> 12) & 7).min(5) as usize;
        let w = (((h >> 15) & 15) + 1) as i32;
        let hh = (((h >> 19) & 15) + 1) as i32;
        let transform = (h >> 23) & 7;
        let flip = (h >> 26) & 1 != 0;
        let m = (a[1] & 0xFFFFFF) as usize * 4;
        let (rgb, tile) = match materials.get(m..m + 4) {
            Some(v) => ([v[0], v[1], v[2]], v[3] as u32),
            None => ([1.0; 3], 0),
        };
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
            let color = byte(rgb[0] * ao) << 16 | byte(rgb[1] * ao) << 8 | byte(rgb[2] * ao);
            let f = canonical(dir, [(local[0] - block[0]) as f32, (local[1] - block[1]) as f32, (local[2] - block[2]) as f32]);
            // The texture's rotation is applied here, once, instead of in the shader for every corner.
            let st = sprite_transform(transform, f);
            let (fu, fv) = (st[0].round() as i32 as u32 & 63, st[1].round() as i32 as u32 & 63);
            out.push(local[0] as u32 | (local[1] as u32) << 5 | (local[2] as u32) << 10 | light << 15);
            out.push(color | fu << 24);
            out.push(section | fv << 22 | fade << 28);
            out.push(tile & 0xFFF | (fade >> 4) << 12);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// The same steps as the shader (ATTR_COMMON).
    fn unpack(s: u32, camera: [i32; 3]) -> [i32; 3] {
        let near = |v: u32, c: i32| ((v as i32 - (c >> 4) + 64) & 127) - 64 + (c >> 4);
        [near(s & 127, camera[0]) << 4, ((s << 10) as i32 >> 24) << 4, near(s >> 7 & 127, camera[2]) << 4]
    }

    #[test]
    fn section_origin_survives_packing() {
        for o in [[0, 0, 0, 7], [-16, -64, 16, -1], [29_999_984, 2016, -30_000_000, 5], [-30_000_000, -2032, 29_999_984, 0]] {
            for d in [-1000, -16, 0, 5, 1000] {
                assert_eq!(unpack(pack_section(o), [o[0] + d, 64, o[2] - d]), [o[0], o[1], o[2]]);
            }
        }
    }

    #[test]
    fn a_block_face_takes_sixteen_bytes_a_corner() {
        let materials = [1.0, 0.5, 0.0, 77.0];
        let mut out = Vec::new();
        // Block 3, 4, 5; facing up; 16 wide, 2 deep.
        let header = 3 | 4 << 4 | 5 << 8 | 1 << 12 | 15 << 15 | 1 << 19;
        convert(0, &[header, 0xFF00_0000, 0x1234_5678, 0], 1, [32, 64, -48, 1 << 16], &materials, &mut out);
        assert_eq!(out.len(), 16);
        assert_eq!(out[0] >> 15, 0x5678);
        assert_eq!(out[1] & 0xFF_FFFF, 0xFF8000);
        assert_eq!(out[3] & 0xFFF, 77);
        let fade = out[2] >> 28 | out[3] >> 12 << 4;
        assert_eq!(fade, 1 << 12);
    }
}
