//! Finds out whether leaving out what is hidden behind the land pays, and which way of finding it is fastest.

/// A way of finding what is hidden.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Way {
    /// From the depths the graphics card drew a few frames ago.
    Card,
    /// From a rough picture the processor draws.
    Processor,
    Off,
}

const WAYS: [(Way, &str); 3] = [
    (Way::Card, "depth from the graphics card"),
    (Way::Processor, "depth drawn on the processor"),
    (Way::Off, "off"),
];

/// Goes round twice: the game speeds up as it warms up, which would favour the last.
const ROUNDS: usize = 2;
const CLEARLY_FASTER: f64 = 0.97;

pub struct Trial {
    best: [f64; WAYS.len()],
    step: usize,
}

impl Trial {
    pub fn new() -> Trial {
        Trial { best: [f64::MAX; WAYS.len()], step: 0 }
    }

    /// The way to measure now, or after the last the one to keep.
    pub fn way(&self) -> Way {
        if !self.done() {
            return WAYS[self.step % WAYS.len()].0;
        }
        let [card, processor, off] = self.best;
        let (on, ms) =
            if processor < card * CLEARLY_FASTER { (Way::Processor, processor) } else { (Way::Card, card) };
        // Off only when clearly faster: hiding also spares mobs and chests behind hills.
        if off < ms * CLEARLY_FASTER {
            Way::Off
        } else {
            on
        }
    }

    pub fn done(&self) -> bool {
        self.step == ROUNDS * WAYS.len()
    }

    /// Takes the time of the way now in use.
    pub fn report(&mut self, ms: f64) {
        let best = &mut self.best[self.step % WAYS.len()];
        *best = best.min(ms);
        self.step += 1;
    }

    pub fn table(&self) -> Vec<String> {
        let row = |(ms, (_, name)): (&f64, &(Way, &str))| {
            format!("  {ms:6.2} ms  hiding things behind terrain: {name} (frame time)")
        };
        self.best.iter().zip(&WAYS).map(row).collect()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn outcome(card: f64, processor: f64, off: f64) -> Way {
        let mut trial = Trial::new();
        while !trial.done() {
            trial.report(match trial.way() {
                Way::Card => card,
                Way::Processor => processor,
                Way::Off => off,
            });
        }
        trial.way()
    }

    #[test]
    fn keeps_the_fastest_way() {
        assert_eq!(outcome(10.0, 8.0, 12.0), Way::Processor);
        assert_eq!(outcome(10.0, 12.0, 8.0), Way::Off);
    }

    #[test]
    fn goes_on_hiding_for_tiny_gains() {
        assert_eq!(outcome(10.0, 9.9, 9.8), Way::Card);
    }

    #[test]
    fn counts_the_better_of_both_rounds() {
        let mut trial = Trial::new();
        for ms in [30.0, 20.0, 15.0, 10.0, 20.0, 15.0] {
            trial.report(ms);
        }
        assert!(trial.done());
        assert_eq!(trial.way(), Way::Card);
    }
}
