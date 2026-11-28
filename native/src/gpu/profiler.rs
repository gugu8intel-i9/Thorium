//! GPU time per part of the frame. A mark ends the running timer and starts one for the new label;
//! label 7 ends the frame. Results are read a few frames later, when the driver has them.

use super::gl::*;
use super::Gpu;
use std::collections::VecDeque;

pub const LABELS: usize = 20;
const FRAME_END: i32 = 7;
const MAX_PENDING: usize = 6;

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
}

impl Profiler {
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
    if p.running {
        (g.glEndQuery)(TIME_ELAPSED);
        p.running = false;
    }
    if label == FRAME_END {
        if let Some(f) = p.open.take() {
            if p.pending.len() >= MAX_PENDING {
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
        out[o] = total;
        p.recycle(f);
        done += 1;
    }
    done as i32
}
