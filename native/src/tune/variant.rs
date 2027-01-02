//! The ways of drawing the land that the tuner can choose between; which is fastest differs from one graphics card to
//! the next.

use std::fmt::Write;

/// How the distance decides which size of a texture is read.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Sampling {
    /// As Minecraft's settings say.
    Normal,
    NoAnisotropy,
    SimpleMip,
    NearestMip,
}

impl Sampling {
    pub const ALL: [Sampling; 4] = [Sampling::Normal, Sampling::NoAnisotropy, Sampling::SimpleMip, Sampling::NearestMip];

    fn words(self) -> &'static str {
        match self {
            Sampling::Normal => "normal sampling",
            Sampling::NoAnisotropy => "no anisotropy",
            Sampling::SimpleMip => "simple mip",
            Sampling::NearestMip => "nearest mip",
        }
    }
}

/// Settings that are None are not chosen yet.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Variant {
    /// Runs of faces at most this many apart are joined into one draw; none if below 0.
    pub gap: i32,
    pub sampling: Sampling,
    /// Draw region by region.
    pub regions: bool,
    /// Join only what touches, whatever the gap.
    pub flat: Option<bool>,
    /// Join equal faces of blocks next to each other.
    pub merge: Option<bool>,
    /// Hand the faces to the driver bit by bit.
    pub pieces: Option<bool>,
}

impl Default for Variant {
    fn default() -> Variant {
        Variant { gap: 256, sampling: Sampling::Normal, regions: false, flat: None, merge: None, pieces: None }
    }
}

impl Variant {
    /// The same way of drawing, with what isn't chosen yet filled in.
    pub fn complete(self, plain: bool) -> Variant {
        Variant { flat: Some(self.is_flat(plain)), merge: Some(self.merges()), ..self }
    }

    pub fn is_flat(&self, plain: bool) -> bool {
        !plain && self.flat == Some(true)
    }

    pub fn merges(&self) -> bool {
        self.merge != Some(false)
    }

    /// Unless chosen, only renderers that run on the processor get the faces in pieces.
    pub fn in_pieces(&self, software: bool) -> bool {
        self.pieces.unwrap_or(software)
    }

    /// How far apart runs may be to be joined. Plain vertices are drawn with one index list made from the runs, so
    /// joining them only adds hidden faces, and apart they keep their order from near to far.
    pub fn gap_for(&self, plain: bool) -> i32 {
        if plain {
            -1
        } else if self.is_flat(plain) {
            0
        } else {
            self.gap
        }
    }

    /// For the config file, and read back by [`Variant::decode`].
    pub fn encode(&self) -> String {
        let mut out = format!("gap{} samp{} reg{}", self.gap, self.sampling as i32, self.regions as i32);
        for (name, value) in [("flat", self.flat), ("merge", self.merge), ("pieces", self.pieces)] {
            if let Some(value) = value {
                let _ = write!(out, " {name}{}", value as i32);
            }
        }
        out
    }

    /// What it can't read gives the default; settings it doesn't know are left out.
    pub fn decode(text: &str) -> Variant {
        text.split_whitespace().try_fold(Variant::default(), Variant::with).unwrap_or_default()
    }

    fn with(self, part: &str) -> Option<Variant> {
        let digits = part.find(|c: char| c == '-' || c.is_ascii_digit())?;
        let (name, value) = (&part[..digits], part[digits..].parse::<i32>().ok()?);
        let on = value == 1;
        Some(match name {
            "gap" => Variant { gap: value, ..self },
            "samp" => Variant { sampling: Sampling::ALL[value.clamp(0, 3) as usize], ..self },
            "reg" => Variant { regions: on, ..self },
            "flat" => Variant { flat: Some(on), ..self },
            "merge" => Variant { merge: Some(on), ..self },
            "pieces" => Variant { pieces: Some(on), ..self },
            _ => self,
        })
    }

    /// In words, for F3 and the tuner's table.
    pub fn describe(&self) -> String {
        let joining = if self.gap < 0 { "near-to-far, unmerged".to_string() } else { format!("merge {}", self.gap) };
        let faces = choice(self.merge, "merged faces, ", "single faces, ");
        let draws = match self.flat {
            Some(true) => "flat draws".to_string(),
            Some(false) => format!("per-range draws, {joining}"),
            None => joining,
        };
        let pieces = choice(self.pieces, ", in pieces", ", whole");
        let regions = if self.regions { ", regions, " } else { ", one batch, " };
        format!("{faces}{draws}{pieces}{regions}{}", self.sampling.words())
    }
}

fn choice(value: Option<bool>, yes: &'static str, no: &'static str) -> &'static str {
    match value {
        None => "",
        Some(true) => yes,
        Some(false) => no,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_back_what_it_wrote() {
        let variant = Variant {
            gap: -1,
            sampling: Sampling::SimpleMip,
            regions: true,
            flat: Some(false),
            merge: Some(true),
            pieces: Some(true),
        };
        assert_eq!(Variant::decode(&variant.encode()), variant);
    }

    #[test]
    fn leaves_unchosen_settings_out_of_the_text() {
        assert_eq!(Variant::default().encode(), "gap256 samp0 reg0");
    }

    #[test]
    fn falls_back_when_the_text_is_missing_or_broken() {
        for text in ["", " ", "gap64 samp", "gap99999999999"] {
            assert_eq!(Variant::decode(text), Variant::default());
        }
    }

    #[test]
    fn skips_settings_it_does_not_know() {
        let old = "gap64 attr1 colour3";
        assert_eq!(Variant::decode(old), Variant { gap: 64, ..Variant::default() });
    }

    #[test]
    fn draws_in_pieces_only_on_the_processor_unless_chosen() {
        let mut variant = Variant::default();
        assert!(variant.in_pieces(true) && !variant.in_pieces(false));
        variant.pieces = Some(true);
        assert!(variant.in_pieces(false));
    }

    #[test]
    fn never_joins_draws_of_plain_vertices() {
        let flat = Variant { flat: Some(true), ..Variant::default() };
        assert_eq!((flat.gap_for(true), flat.gap_for(false)), (-1, 0));
        assert_eq!(Variant::default().gap_for(false), 256);
    }

    #[test]
    fn describes_itself_in_words() {
        assert_eq!(Variant::default().describe(), "merge 256, one batch, normal sampling");
        let chosen = Variant { gap: -1, flat: Some(false), merge: Some(true), ..Variant::default() };
        let words = "merged faces, per-range draws, near-to-far, unmerged, one batch, normal sampling";
        assert_eq!(chosen.describe(), words);
    }
}
