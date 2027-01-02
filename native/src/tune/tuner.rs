//! Times the ways of drawing the land, one after the other, and keeps the fastest.

use super::hiding::{Trial, Way};
use super::search::Search;
use super::variant::Variant;
use crate::kernels;
use std::sync::atomic::Ordering;

const SECOND: i64 = 1_000_000_000;
const REBUILD: i64 = 40 * SECOND;
/// It takes a moment until the first builders are sent.
const START: i64 = SECOND;
const SETTLE: i64 = 3 * SECOND / 2;
const SETTLE_PAIR: i64 = SECOND / 2;
const MEASURE: i64 = 2 * SECOND;
const MEASURE_PAIR: i64 = 6 * SECOND / 5;
const MOST_SAMPLES: usize = 4096;

/// One frame, as the tuner sees it. Times are in nanoseconds unless they say otherwise.
#[derive(Clone, Copy, Default)]
pub struct Tick {
    pub now: i64,
    /// The game is paused or in the background.
    pub held: bool,
    /// Nothing is being built or waits for a builder.
    pub all_built: bool,
    /// How long the card took to draw the land, in milliseconds, where the driver tells it.
    pub card_ms: Option<f64>,
}

enum Phase {
    /// Waits for the world to be built again.
    Rebuilding,
    Settling,
    Measuring,
}

struct Run {
    search: Search,
    hiding: Option<Trial>,
    phase: Phase,
    phase_start: i64,
    /// Whether the card's own times are compared, or those of whole frames; None until the first measurement.
    card_timed: Option<bool>,
    samples: Vec<f64>,
}

#[derive(Default)]
pub struct Tuner {
    /// How the land is drawn now.
    pub variant: Variant,
    plain: bool,
    run: Option<Run>,
    last_frame: i64,
    /// How long handing over the draws has taken since the last frame.
    pub draw_nanos: i64,
    /// The way of hiding things to change to, until Java has taken it.
    pub way: Option<Way>,
    /// Set when a new variant needs the world built again, until Java has done so.
    pub rebuild: bool,
    /// What to tell the player.
    pub lines: Vec<String>,
    /// What the last tuning measured.
    pub last_table: Vec<String>,
}

impl Tuner {
    pub fn new(plain: bool) -> Tuner {
        Tuner { plain, ..Tuner::default() }
    }

    pub fn running(&self) -> bool {
        self.run.is_some()
    }

    /// Changes the way the land is drawn.
    pub fn set(&mut self, variant: Variant) {
        self.rebuild |= variant.merges() != self.variant.merges();
        self.variant = variant;
        kernels::MERGE_FACES.store(variant.merges(), Ordering::Relaxed);
    }

    pub fn start(&mut self, now: i64) {
        let first = self.variant.complete(self.plain);
        let search = Search::new(first, self.plain);
        self.run = Some(Run {
            search,
            hiding: None,
            phase: Phase::Settling,
            phase_start: now,
            card_timed: None,
            samples: Vec::new(),
        });
        self.set(first);
        self.say("Thorium: tuning terrain drawing (about a minute). Stand still for best results.");
    }

    /// The world was left in the middle of it: back to the safe default.
    pub fn stop(&mut self) {
        if self.run.take().is_some_and(|run| run.hiding.is_some()) {
            self.way = Some(Way::Card);
        }
    }

    fn say(&mut self, line: impl Into<String>) {
        self.lines.push(line.into());
    }

    /// Called after every frame. `hides` is whether the player wants things behind the land left out at all.
    pub fn frame(&mut self, tick: Tick, hides: bool) {
        let interval = if self.last_frame == 0 { 0 } else { tick.now - self.last_frame };
        self.last_frame = tick.now;
        let drawing_ms = std::mem::take(&mut self.draw_nanos) as f64 / 1e6;
        let Some(run) = self.run.as_mut() else { return };
        let passed = tick.now - run.phase_start;
        let in_pairs = run.hiding.is_none() && run.search.in_pairs;
        if tick.held {
            (run.phase, run.phase_start) = (Phase::Settling, tick.now);
            return;
        }
        let by_card = run.hiding.is_none() && run.card_timed == Some(true);
        if by_card && tick.card_ms.is_none() {
            // The driver's times turned out to be wrong: those so far are worth nothing.
            run.search = Search::new(run.search.start, self.plain);
            run.card_timed = Some(false);
            let first = run.search.start;
            (run.phase, run.phase_start) = (Phase::Settling, tick.now);
            self.try_out(first);
            return;
        }
        match run.phase {
            Phase::Rebuilding => {
                if tick.all_built && passed > START || passed > REBUILD {
                    (run.phase, run.phase_start) = (Phase::Settling, tick.now);
                }
            }
            Phase::Settling => {
                if passed >= if in_pairs { SETTLE_PAIR } else { SETTLE } {
                    (run.phase, run.phase_start) = (Phase::Measuring, tick.now);
                    run.samples.clear();
                    // Drivers that need plain vertices also get timers wrong; whole frames are what the player feels.
                    let usable = !self.plain && tick.card_ms.is_some();
                    run.card_timed.get_or_insert(usable);
                }
            }
            Phase::Measuring => {
                // Whole frames for hiding as well: it costs processor time and saves drawing.
                let card = tick.card_ms.filter(|_| by_card);
                let sample = card.map_or(interval as f64 / 1e6, |ms| ms.max(drawing_ms));
                if run.samples.len() < MOST_SAMPLES {
                    run.samples.push(sample);
                }
                if passed >= if in_pairs { MEASURE_PAIR } else { MEASURE } {
                    let ms = median(&mut run.samples);
                    (run.phase, run.phase_start) = (Phase::Settling, tick.now);
                    self.report(ms, hides);
                }
            }
        }
    }

    fn report(&mut self, ms: f64, hides: bool) {
        let Some(run) = self.run.as_mut() else { return };
        if let Some(trial) = run.hiding.as_mut() {
            trial.report(ms);
            self.way = Some(trial.way());
            if trial.done() {
                self.finish();
            }
            return;
        }
        run.search.report(ms);
        if let Some(next) = run.search.current {
            self.try_out(next);
            return;
        }
        let best = run.search.best;
        if hides {
            let trial = Trial::new();
            self.way = Some(trial.way());
            run.hiding = Some(trial);
            self.try_out(best);
        } else {
            self.finish();
        }
    }

    fn try_out(&mut self, variant: Variant) {
        self.set(variant);
        if let Some(run) = self.run.as_mut().filter(|_| self.rebuild) {
            run.phase = Phase::Rebuilding;
        }
    }

    fn finish(&mut self) {
        let Some(run) = self.run.take() else { return };
        self.last_table = run.search.table();
        self.last_table.extend(run.hiding.iter().flat_map(Trial::table));
        self.lines.extend_from_slice(&self.last_table);
        self.set(run.search.best);
        let hiding = match run.hiding.map(|trial| trial.way()) {
            Some(Way::Processor) => ", hiding by depth drawn on the processor",
            Some(Way::Off) => ", no hiding behind terrain",
            _ => "",
        };
        self.say(format!("Thorium: using {}{hiding}.", self.variant.describe()));
    }
}

fn median(samples: &mut [f64]) -> f64 {
    samples.sort_by(f64::total_cmp);
    match samples {
        [] => f64::MAX,
        s if s.len() % 2 == 1 => s[s.len() / 2],
        s => (s[s.len() / 2 - 1] + s[s.len() / 2]) / 2.0,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const FRAME: i64 = SECOND / 50;

    /// Plays on until the tuner is done, with frames as long as `ms` says.
    fn play(tuner: &mut Tuner, hides: bool, ms: impl Fn(&Variant, Option<Way>) -> f64) -> i64 {
        let (mut now, mut way) = (SECOND, None);
        tuner.start(now);
        while tuner.running() {
            now += (ms(&tuner.variant, way) * 1e6) as i64;
            tuner.frame(Tick { now, all_built: true, ..Tick::default() }, hides);
            way = tuner.way.take().or(way);
            assert!(now < 300 * SECOND, "never ends");
        }
        now
    }

    #[test]
    fn keeps_the_fastest_and_says_so() {
        let mut tuner = Tuner::new(true);
        play(&mut tuner, false, |v, _| if v.regions { 10.0 } else { 20.0 });
        assert!(tuner.variant.regions);
        assert!(tuner.lines.last().unwrap().starts_with("Thorium: using merged faces"));
        assert!(!tuner.last_table.is_empty());
        assert!(!tuner.rebuild, "nothing changed that is built into the meshes");
    }

    #[test]
    fn tries_the_ways_of_hiding_last() {
        let mut tuner = Tuner::new(true);
        let mut last = None;
        let (mut now, slow) = (SECOND, 20 * SECOND / 1000);
        tuner.start(now);
        while tuner.running() {
            now += if last == Some(Way::Off) { slow / 2 } else { slow };
            tuner.frame(Tick { now, ..Tick::default() }, true);
            last = tuner.way.take().or(last);
        }
        assert_eq!(last, Some(Way::Off));
        assert!(tuner.lines.last().unwrap().ends_with("no hiding behind terrain."));
    }

    #[test]
    fn a_pause_starts_the_measurement_again() {
        let mut tuner = Tuner::new(true);
        tuner.start(0);
        let mut now = 0;
        for i in 0..1000 {
            now += FRAME;
            tuner.frame(Tick { now, held: i % 20 == 0, ..Tick::default() }, false);
        }
        assert!(tuner.running());
        assert_eq!(tuner.variant, Variant::default().complete(true));
    }

    #[test]
    fn leaving_the_world_turns_hiding_back_on() {
        let mut tuner = Tuner::new(true);
        let mut now = SECOND;
        tuner.start(now);
        while tuner.way != Some(Way::Off) {
            now += FRAME;
            tuner.frame(Tick { now, ..Tick::default() }, true);
        }
        tuner.stop();
        assert_eq!(tuner.way, Some(Way::Card));
        assert!(!tuner.running());
    }

    #[test]
    fn starts_over_when_the_cards_times_turn_out_wrong() {
        let mut tuner = Tuner::new(false);
        let mut now = SECOND;
        tuner.start(now);
        while tuner.running() {
            now += if tuner.variant.regions { FRAME / 2 } else { FRAME };
            let card_ms = (now < 10 * SECOND).then_some(0.1);
            tuner.frame(Tick { now, all_built: true, card_ms, ..Tick::default() }, false);
        }
        assert!(tuner.variant.regions);
        assert!(tuner.last_table[1..].iter().all(|row| !row.starts_with("    0.10")), "{:?}", tuner.last_table);
    }

    #[test]
    fn waits_for_a_rebuilt_world() {
        let mut tuner = Tuner::new(false);
        let mut now = SECOND;
        tuner.start(now);
        while !std::mem::take(&mut tuner.rebuild) {
            now += FRAME;
            tuner.frame(Tick { now, ..Tick::default() }, false);
        }
        let changed = now;
        let single = tuner.variant;
        while tuner.variant == single && tuner.running() {
            now += FRAME;
            tuner.frame(Tick { now, all_built: now - changed > 5 * SECOND, ..Tick::default() }, false);
        }
        assert!((8 * SECOND..10 * SECOND).contains(&(now - changed)), "{}", now - changed);
    }

    #[test]
    fn takes_the_middle_of_all_times() {
        assert_eq!(median(&mut [9.0, 1.0, 5.0]), 5.0);
        assert_eq!(median(&mut [9.0, 1.0, 5.0, 7.0]), 6.0);
    }
}
