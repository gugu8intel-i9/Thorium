//! GPU time per part of the frame. A mark ends the running timer and starts one for the new label;
//! label 7 ends the frame. Results are read a few frames later, when the driver has them.
//!
//! Some drivers (old Macs) accept the timers and never give a time. There, one frame in SAMPLE_EVERY is timed by
//! waiting for the card at every mark instead; begin_frame then returns a negative count.

use super::gl::*;
use super::Gpu;
use std::collections::VecDeque;
use std::time::Instant;

pub const LABELS: usize = 20;
const FRAME_END: i32 = 7;
const MAX_PENDING: usize = 6;
/// Result slot (no label uses it) for the time spent waiting for the card in a frame timed by waiting.
const WAITED: usize = 19;
/// Frames without a single time before the timers are given up.
const GIVE_UP_AFTER: u32 = 60;
/// Rare enough that these slower frames stay out of the slowest 1%.
const SAMPLE_EVERY: u32 = 120;

struct Sample {
    since: Instant,
    label: usize,
    ms: [f64; LABELS],
}

#[derive(Default)]
pub struct Frame {
    parts: Vec<(i32, GLuint)>,
}

#[derive(Default)]
pub struct Profiler {
    open: Option<Frame>,
    running: bool,
    pending: VecDeque<Frame>,
    pool: Vec<GLuint>,
    works: bool,
    empty: u32,
    frames: u32,
    sample: Option<Sample>,
    sampled: Option<[f64; LABELS]>,
}

impl Profiler {
    fn waits(&self) -> bool {
        !self.works && self.empty >= GIVE_UP_AFTER
    }

    unsafe fn query(&mut self, g: &Gl) -> GLuint {
        if let Some(q) = self.pool.pop() {
            return q;
        }
        let mut q = 0;
        (g.glGenQueries)(1, &mut q);
        q
    }

    fn recycle(&mut self, f: Frame) {
        self.pool.extend(f.parts.into_iter().map(|(_, q)| q));
    }
}

pub unsafe fn mark(gpu: &mut Gpu, label: i32) {
    let g = &gpu.gl;
    let p = &mut gpu.profiler;
    if p.waits() {
        if let Some(s) = p.sample.as_mut() {
            let before = Instant::now();
            (g.glFinish)();
            let now = Instant::now();
            s.ms[s.label] += (now - s.since).as_secs_f64() * 1.0e3;
            s.ms[WAITED] += (now - before).as_secs_f64() * 1.0e3;
            s.since = now;
            if label == FRAME_END {
                p.sampled = p.sample.take().map(|s| s.ms);
            } else if label >= 0 && (label as usize) < WAITED {
                s.label = label as usize;
            }
        }
        return;
    }
    if p.running {
        (g.glEndQuery)(TIME_ELAPSED);
        p.running = false;
    }
    if label == FRAME_END {
        if let Some(f) = p.open.take() {
            if p.pending.len() >= MAX_PENDING {
                p.empty += 1;
                let old = p.pending.pop_front().unwrap();
                p.recycle(old);
            }
            p.pending.push_back(f);
        }
        return;
    }
    if label < 0 || label as usize >= LABELS {
        return;
    }
    if p.open.is_none() {
        p.open = Some(Frame::default());
    }
    let q = p.query(g);
    (g.glBeginQuery)(TIME_ELAPSED, q);
    p.running = true;
    p.open.as_mut().unwrap().parts.push((label, q));
}

/// Test switch: behave like a driver whose timers stay empty.
fn no_timers() -> bool {
    static SET: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
    *SET.get_or_init(|| std::env::var_os("THORIUM_NO_TIMERS").is_some())
}

/// Writes 20 doubles per finished frame (total, then ms per label) and returns how many frames.
pub unsafe fn begin_frame(gpu: &mut Gpu, out: &mut [f64]) -> i32 {
    let g = &gpu.gl;
    let p = &mut gpu.profiler;
    // A frame still open here lost its end mark (timing was switched off part-way): drop it.
    if let Some(f) = p.open.take() {
        if p.running {
            (g.glEndQuery)(TIME_ELAPSED);
            p.running = false;
        }
        p.recycle(f);
    }
    if p.waits() {
        while let Some(f) = p.pending.pop_front() {
            p.recycle(f);
        }
        p.frames += 1;
        p.sample = None;
        if p.frames % SAMPLE_EVERY == 1 {
            // Work left over from before this frame is not this frame's.
            (g.glFinish)();
            p.sample = Some(Sample { since: Instant::now(), label: 0, ms: [0.0; LABELS] });
        }
        return match p.sampled.take() {
            Some(ms) => {
                out[..LABELS].copy_from_slice(&ms);
                out[0] = ms[..WAITED].iter().sum();
                -1
            }
            None => 0,
        };
    }
    let mut done = 0usize;
    while let Some(front) = p.pending.front() {
        if (done + 1) * LABELS > out.len() {
            break;
        }
        let ready = match front.parts.last() {
            None => true,
            Some(&(_, q)) => {
                let mut available = 0;
                (g.glGetQueryObjectiv)(q, QUERY_RESULT_AVAILABLE, &mut available);
                available != 0
            }
        };
        if !ready {
            break;
        }
        let f = p.pending.pop_front().unwrap();
        let o = done * LABELS;
        out[o..o + LABELS].fill(0.0);
        let mut total = 0.0;
        for &(label, q) in &f.parts {
            let mut ns = 0i64;
            (g.glGetQueryObjecti64v)(q, QUERY_RESULT, &mut ns);
            let ms = ns as f64 / 1.0e6;
            total += ms;
            if label > 0 {
                out[o + label as usize] += ms;
            }
        }
        if no_timers() {
            out[o..o + LABELS].fill(0.0);
            total = 0.0;
        }
        out[o] = total;
        if total > 0.0 {
            p.works = true;
        } else {
            p.empty += 1;
        }
        p.recycle(f);
        done += 1;
    }
    done as i32
}
