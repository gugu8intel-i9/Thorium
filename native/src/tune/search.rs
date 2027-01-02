//! Finds the fastest [`Variant`] by trying one setting after the other.

use super::variant::{Sampling, Variant};
use std::collections::VecDeque;

/// How much of the best time a setting may take to replace it.
const MOST: f64 = 0.97;

type Setting = fn(Variant) -> Vec<Variant>;

pub struct Search {
    /// Whole-frame times drift while the game warms up, so each setting takes turns with the best one so far: best,
    /// new, best, new. It wins only if it was faster both times.
    pub in_pairs: bool,
    pub start: Variant,
    settings: VecDeque<Setting>,
    queue: VecDeque<Variant>,
    rows: Vec<String>,
    pair: Vec<f64>,
    pub best: Variant,
    best_ms: f64,
    rival: Option<Variant>,
    /// The one to measure next, or None when done.
    pub current: Option<Variant>,
}

impl Search {
    pub fn new(start: Variant, plain: bool) -> Search {
        // Merging faces changes every chunk: with plain vertices it always won, and trying it would reload the world in
        // the middle of play.
        let settings: &[Setting] =
            if plain { &[regions, samplings, pieces] } else { &[flat, gaps, regions, samplings, merging] };
        Search {
            in_pairs: plain,
            start,
            settings: settings.iter().copied().collect(),
            queue: VecDeque::new(),
            rows: Vec::new(),
            pair: Vec::new(),
            best: start,
            best_ms: f64::MAX,
            rival: None,
            current: Some(start),
        }
    }

    /// Takes the time the current one was measured at, and moves on to the next.
    pub fn report(&mut self, ms: f64) {
        if let Some(rival) = self.rival {
            self.report_pair(rival, ms);
            return;
        }
        let Some(tried) = self.current else { return };
        self.rows.push(row(ms, &tried));
        if ms < self.best_ms * MOST {
            self.best = tried;
            self.best_ms = ms;
        }
        self.advance();
    }

    fn report_pair(&mut self, tried: Variant, ms: f64) {
        self.pair.push(ms);
        let &[old, new, old_again, new_again] = &self.pair[..] else {
            self.current = Some(if self.pair.len() % 2 == 0 { self.best } else { tried });
            return;
        };
        let (before, after) = (old + old_again, new + new_again);
        self.rows.push(format!("{} (was {:.2})", row(after / 2.0, &tried), before / 2.0));
        if after < before * MOST && new < old && new_again < old_again {
            self.best = tried;
        }
        self.pair.clear();
        self.advance();
    }

    fn advance(&mut self) {
        while self.queue.is_empty() {
            let Some(setting) = self.settings.pop_front() else { break };
            self.queue.extend(setting(self.best).into_iter().filter(|v| *v != self.best));
        }
        let next = self.queue.pop_front();
        self.rival = next.filter(|_| self.in_pairs);
        self.current = if self.rival.is_some() { Some(self.best) } else { next };
    }

    pub fn table(&self) -> Vec<String> {
        let mut table = vec!["Thorium tune (median time per setting):".to_string()];
        table.extend_from_slice(&self.rows);
        table
    }
}

fn row(ms: f64, variant: &Variant) -> String {
    format!("  {ms:6.2} ms  {}", variant.describe())
}

fn flat(best: Variant) -> Vec<Variant> {
    [true, false].map(|on| Variant { flat: Some(on), ..best }).into()
}

fn gaps(best: Variant) -> Vec<Variant> {
    if best.flat == Some(true) {
        return Vec::new();
    }
    [256, 4096, 0, -1].map(|gap| Variant { gap, ..best }).into()
}

fn regions(best: Variant) -> Vec<Variant> {
    [false, true].map(|regions| Variant { regions, ..best }).into()
}

fn samplings(best: Variant) -> Vec<Variant> {
    Sampling::ALL.map(|sampling| Variant { sampling, ..best }).into()
}

fn pieces(best: Variant) -> Vec<Variant> {
    [false, true].map(|on| Variant { pieces: Some(on), ..best }).into()
}

fn merging(best: Variant) -> Vec<Variant> {
    vec![Variant { merge: Some(!best.merges()), ..best }]
}

#[cfg(test)]
mod tests {
    use super::*;

    fn search(plain: bool, mut cost: impl FnMut(&Variant) -> f64) -> Variant {
        let mut search = Search::new(Variant::default(), plain);
        while let Some(current) = search.current {
            search.report(cost(&current));
        }
        search.best
    }

    #[test]
    fn finds_the_fastest_of_each_setting() {
        let simple = |v: &Variant| v.sampling == Sampling::SimpleMip;
        let best = search(true, |v| 10.0 - 2.0 * v.regions as i32 as f64 - 3.0 * simple(v) as i32 as f64);
        assert!(best.regions && simple(&best));
    }

    #[test]
    fn tries_joining_draws_on_newer_cards() {
        let best = search(false, |v| if v.gap == 4096 && v.flat == Some(false) { 5.0 } else { 10.0 });
        assert_eq!(best.gap, 256, "flat or not makes no difference, so it stays unchosen and gaps are tried as they are");
        let best = search(false, |v| if v.gap == 4096 { 5.0 } else { 10.0 });
        assert_eq!(best.gap, 4096);
    }

    #[test]
    fn stays_with_what_it_has_for_tiny_gains() {
        assert!(!search(true, |v| if v.regions { 9.9 } else { 10.0 }).regions);
    }

    #[test]
    fn is_not_fooled_by_the_game_warming_up() {
        let mut ms = 20.0;
        let best = search(true, |_| {
            ms *= 0.99;
            ms
        });
        assert_eq!(best, Variant::default());
    }
}
