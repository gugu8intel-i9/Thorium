//! The smaller copies of a texture, exactly as Minecraft makes them (MipmapGenerator and
//! TextureUtil), only faster. Pixels are bytes in the order red, green, blue, alpha.

use std::collections::VecDeque;
use std::sync::OnceLock;

/// How the copies treat see-through pixels; the numbers are those NativeMips.java passes.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Strategy {
    Mean,
    Cutout,
    StrictCutout,
    DarkCutout,
}

impl Strategy {
    pub fn from_number(n: i32) -> Option<Strategy> {
        match n {
            0 => Some(Strategy::Mean),
            1 => Some(Strategy::Cutout),
            2 => Some(Strategy::StrictCutout),
            3 => Some(Strategy::DarkCutout),
            _ => None,
        }
    }

    fn cutoff(self) -> f32 {
        if self == Strategy::StrictCutout {
            0.3
        } else {
            0.5
        }
    }
}

/// One size of the texture.
pub struct Image<'a> {
    pub width: usize,
    pub height: usize,
    pub pixels: &'a mut [u32],
}

struct Tables {
    to_linear: [u16; 256],
    to_srgb: [u8; 1024],
}

fn tables() -> &'static Tables {
    static TABLES: OnceLock<Tables> = OnceLock::new();
    TABLES.get_or_init(|| {
        let mut t = Tables { to_linear: [0; 256], to_srgb: [0; 1024] };
        for (i, out) in t.to_linear.iter_mut().enumerate() {
            let x = i as f32 / 255.0;
            let linear =
                if x >= 0.04045 { ((x as f64 + 0.055) / 1.055).powf(2.4) as f32 } else { x / 12.92 };
            *out = (linear * 1023.0 + 0.5).floor() as u16;
        }
        for (i, out) in t.to_srgb.iter_mut().enumerate() {
            let x = i as f32 / 1023.0;
            let srgb = if x >= 0.0031308 {
                (1.055 * (x as f64).powf(0.4166666666666667) - 0.055) as f32
            } else {
                12.92 * x
            };
            *out = (srgb * 255.0 + 0.5).floor() as u8;
        }
        t
    })
}

#[inline]
fn alpha(pixel: u32) -> u32 {
    pixel >> 24
}

#[inline]
fn channel(pixel: u32, n: u32) -> u32 {
    pixel >> (n * 8) & 0xFF
}

/// Gives see-through pixels the color of the nearest visible one, so that no dark edge shows.
pub fn solidify(image: &mut Image) {
    let (w, h) = (image.width, image.height);
    let mut distance = vec![i32::MAX; w * h];
    let mut nearest = vec![0u32; w * h];
    let mut queue = VecDeque::new();
    for x in 0..w {
        for y in 0..h {
            let i = x + y * w;
            if alpha(image.pixels[i]) != 0 {
                distance[i] = 0;
                nearest[i] = image.pixels[i];
                queue.push_back(i);
            }
        }
    }
    if queue.len() == w * h {
        return;
    }
    while let Some(i) = queue.pop_front() {
        let (x, y) = (i % w, i / w);
        let neighbours = [
            (x + 1 < w).then(|| i + 1),
            (x > 0).then(|| i.wrapping_sub(1)),
            (y + 1 < h).then(|| i + w),
            (y > 0).then(|| i.wrapping_sub(w)),
        ];
        for n in neighbours.into_iter().flatten() {
            if distance[n] > distance[i] + 1 {
                distance[n] = distance[i] + 1;
                nearest[n] = nearest[i];
                queue.push_back(n);
            }
        }
    }
    for (pixel, color) in image.pixels.iter_mut().zip(nearest) {
        if alpha(*pixel) == 0 {
            *pixel = color & 0xFF_FFFF;
        }
    }
}

/// Gives see-through pixels a darker version of the darkest color there is.
pub fn fill_dark(image: &mut Image) {
    let brightness = |p: u32| channel(p, 0) + channel(p, 1) + channel(p, 2);
    let mut darkest = u32::MAX;
    let mut least = u32::MAX;
    for x in 0..image.width {
        for y in 0..image.height {
            let pixel = image.pixels[x + y * image.width];
            if alpha(pixel) != 0 && brightness(pixel) < least {
                least = brightness(pixel);
                darkest = pixel;
            }
        }
    }
    let dark = |n: u32| (3 * channel(darkest, n) / 4) << (n * 8);
    let fill = dark(0) | dark(1) | dark(2);
    for pixel in image.pixels.iter_mut().filter(|p| alpha(**p) == 0) {
        *pixel = fill;
    }
}

/// How much of the image stays visible when everything fainter than `cutoff` is left out.
fn coverage(alphas: &[f32], w: usize, h: usize, cutoff: f32) -> f32 {
    const STEPS: [f32; 4] = [0.125, 0.375, 0.625, 0.875];
    let mut total = 0.0f32;
    for y in 0..h.saturating_sub(1) {
        let (row, below) = (&alphas[y * w..][..w], &alphas[(y + 1) * w..][..w]);
        for x in 0..w.saturating_sub(1) {
            let (a, b, c, d) = (row[x], row[x + 1], below[x], below[x + 1]);
            // The same value at every corner is that value in between as well: the weights are
            // exact and add up to one, so only 0 and 1 are certain not to be rounded.
            if a == b && a == c && a == d && (a == 0.0 || a == 1.0) {
                total += a;
                continue;
            }
            let mut hits = 0u32;
            for fy in STEPS {
                for fx in STEPS {
                    let value = a * (1.0 - fx) * (1.0 - fy)
                        + b * fx * (1.0 - fy)
                        + c * (1.0 - fx) * fy
                        + d * fx * fy;
                    hits += (value > cutoff) as u32;
                }
            }
            total += hits as f32 / 16.0;
        }
    }
    total / ((w as i32 - 1) * (h as i32 - 1)) as f32
}

fn alphas(image: &Image, scale: f32) -> Vec<f32> {
    image.pixels.iter().map(|p| (alpha(*p) as f32 / 255.0 * scale).clamp(0.0, 1.0)).collect()
}

/// Changes the alpha so that as much stays visible as in the full size.
fn keep_coverage(image: &mut Image, wanted: f32, cutoff: f32, bias: f32) {
    let (mut low, mut high) = (0.0f32, 4.0f32);
    let (mut scale, mut best_scale, mut best_error) = (1.0f32, 1.0f32, f32::MAX);
    for _ in 0..5 {
        let now = coverage(&alphas(image, scale), image.width, image.height, cutoff);
        let error = (now - wanted).abs();
        if error < best_error {
            best_error = error;
            best_scale = scale;
        }
        if now < wanted {
            low = scale;
        } else if now > wanted {
            high = scale;
        } else {
            break;
        }
        scale = (low + high) * 0.5;
    }
    for pixel in image.pixels.iter_mut() {
        let value = alpha(*pixel) as f32 / 255.0 * best_scale + bias + 0.025;
        let scaled = (value.clamp(0.0, 1.0) * 255.0).floor() as u32;
        *pixel = scaled << 24 | *pixel & 0xFF_FFFF;
    }
}

fn mean(p: [u32; 4]) -> u32 {
    let t = tables();
    let color = |n: u32| {
        let sum: u32 = p.iter().map(|p| t.to_linear[channel(*p, n) as usize] as u32).sum();
        (t.to_srgb[(sum / 4) as usize] as u32) << (n * 8)
    };
    let a = p.iter().map(|p| alpha(*p)).sum::<u32>() / 4;
    a << 24 | color(0) | color(1) | color(2)
}

/// Counts see-through pixels as black, for leaves seen from far away.
fn dark_mean(p: [u32; 4]) -> u32 {
    let t = tables();
    let color = |n: u32| {
        let mut sum = 0.0f32;
        for pixel in p.iter().filter(|p| alpha(**p) != 0) {
            sum += t.to_linear[channel(*pixel, n) as usize] as f32 / 1023.0;
        }
        (t.to_srgb[(sum / 4.0 * 1023.0).floor() as usize] as u32) << (n * 8)
    };
    color(0) | color(1) | color(2) | color(3)
}

fn shrink(from: &Image, to: &mut Image, strategy: Strategy) {
    for y in 0..to.height {
        for x in 0..to.width {
            let i = x * 2 + y * 2 * from.width;
            let four = [
                from.pixels[i],
                from.pixels[i + 1],
                from.pixels[i + from.width],
                from.pixels[i + from.width + 1],
            ];
            to.pixels[x + y * to.width] =
                if strategy == Strategy::DarkCutout { dark_mean(four) } else { mean(four) };
        }
    }
}

/// Fills `levels[1..]` from `levels[0]`; `clean` also fixes the colors of see-through pixels.
pub fn generate(levels: &mut [Image], strategy: Strategy, bias: f32, clean: bool) {
    let Some(first) = levels.first_mut() else { return };
    if clean && strategy == Strategy::DarkCutout {
        fill_dark(first);
    } else if clean && strategy != Strategy::Mean {
        solidify(first);
    }
    let wanted = coverage(&alphas(first, 1.0), first.width, first.height, strategy.cutoff());
    for i in 1..levels.len() {
        let (before, rest) = levels.split_at_mut(i);
        shrink(&before[i - 1], &mut rest[0], strategy);
        if strategy != Strategy::Mean {
            keep_coverage(&mut rest[0], wanted, strategy.cutoff(), bias);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const RED: u32 = 0xFF00_00FF;

    fn image(pixels: &mut [u32], width: usize) -> Image<'_> {
        Image { width, height: pixels.len() / width, pixels }
    }

    #[test]
    fn see_through_pixels_take_the_nearest_color() {
        let mut pixels = [RED, 0, 0, 0, 0, 0, 0, 0, 0xFF00_FF00];
        solidify(&mut image(&mut pixels, 3));
        assert_eq!(pixels[0], RED);
        assert_eq!(pixels[1], 0x0000_00FF);
        assert_eq!(pixels[5], 0x0000_FF00);
    }

    #[test]
    fn an_empty_image_stays_empty() {
        let mut pixels = [0u32; 16];
        solidify(&mut image(&mut pixels, 4));
        assert_eq!(pixels, [0; 16]);
    }

    #[test]
    fn dark_fill_uses_the_darkest_color() {
        let mut pixels = [0xFF64_6464, 0xFF08_0808, 0, 0];
        fill_dark(&mut image(&mut pixels, 2));
        assert_eq!(pixels[2], 0x0006_0606);
    }

    #[test]
    fn one_color_stays_that_color_in_every_size() {
        let (mut a, mut b, mut c) = ([RED; 16], [0u32; 4], [0u32; 1]);
        let mut levels = [image(&mut a, 4), image(&mut b, 2), image(&mut c, 1)];
        generate(&mut levels, Strategy::Mean, 0.0, true);
        assert_eq!(b, [RED; 4]);
        assert_eq!(c, [RED]);
    }

    #[test]
    fn half_covered_cutouts_stay_about_half_covered() {
        let mut a: Vec<u32> = (0..256).map(|i| if i % 16 < 8 { RED } else { 0 }).collect();
        let mut b = vec![0u32; 64];
        let mut levels = [image(&mut a, 16), image(&mut b, 8)];
        generate(&mut levels, Strategy::Cutout, 0.0, true);
        let visible = b.iter().filter(|p| alpha(**p) > 127).count();
        assert!((24..=40).contains(&visible), "{visible}");
    }
}
