//! Thorium native core: the C functions Java calls through the foreign function API.
//! Every exported function is safe to call with the arguments NativeCore.java / Gpu.java pass.

mod api;
pub mod cull;
pub mod gpu;
pub mod graph;
pub mod kernels;
pub mod mesh;
pub mod mips;
pub mod raster;
pub mod scene;
pub mod shaders;
pub mod threads;

use std::slice;
use std::sync::atomic::Ordering;

const ABI_VERSION: i32 = 14;

/// Runs `f`, turning a Rust panic into `fallback` instead of tearing down the game.
fn guard<T>(fallback: T, f: impl FnOnce() -> T) -> T {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(f)).unwrap_or(fallback)
}

unsafe fn sl<'a, T>(p: *const T, n: usize) -> &'a [T] {
    if p.is_null() || n == 0 {
        &[]
    } else {
        slice::from_raw_parts(p, n)
    }
}

unsafe fn sl_mut<'a, T>(p: *mut T, n: usize) -> &'a mut [T] {
    if p.is_null() || n == 0 {
        &mut []
    } else {
        slice::from_raw_parts_mut(p, n)
    }
}

unsafe fn copy_str(s: &str, out: *mut u8, cap: i32) -> i32 {
    let n = s.len().min(cap.max(0) as usize);
    std::ptr::copy_nonoverlapping(s.as_ptr(), out, n);
    n as i32
}

#[no_mangle]
pub extern "C" fn thorium_abi_version() -> i32 {
    ABI_VERSION
}

// ------------------------------------------------------------------ CPU kernels

#[no_mangle]
pub extern "C" fn thorium_set_merge_faces(merge: i32) {
    kernels::MERGE_FACES.store(merge != 0, Ordering::Relaxed);
}

#[no_mangle]
pub extern "C" fn thorium_lz4_bound(n: i32) -> i32 {
    lz4_flex::block::get_maximum_output_size(n.max(0) as usize) as i32
}

#[no_mangle]
pub unsafe extern "C" fn thorium_lz4_compress(src: *const u8, n: i32, dst: *mut u8, cap: i32) -> i32 {
    guard(-1, || {
        match lz4_flex::block::compress_into(sl(src, n.max(0) as usize), sl_mut(dst, cap.max(0) as usize)) {
            Ok(written) => written as i32,
            Err(_) => -1,
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_lz4_decompress(src: *const u8, n: i32, dst: *mut u8, cap: i32) -> i32 {
    guard(-1, || {
        match lz4_flex::block::decompress_into(sl(src, n.max(0) as usize), sl_mut(dst, cap.max(0) as usize)) {
            Ok(written) => written as i32,
            Err(_) => -1,
        }
    })
}

/// Makes the smaller copies of a texture; `pixels` has the address of every size, biggest first.
/// Returns 0 if it can't.
#[no_mangle]
pub unsafe extern "C" fn thorium_mips(
    pixels: *const i64,
    count: i32,
    width: i32,
    height: i32,
    strategy: i32,
    bias: f32,
    clean: i32,
) -> i32 {
    guard(0, || {
        let Some(strategy) = mips::Strategy::from_number(strategy) else { return 0 };
        let mut levels: Vec<mips::Image> = sl(pixels, count.max(0) as usize)
            .iter()
            .enumerate()
            .map(|(i, address)| {
                let (w, h) = (width as usize >> i, height as usize >> i);
                mips::Image { width: w, height: h, pixels: sl_mut(*address as *mut u32, w * h) }
            })
            .collect();
        mips::generate(&mut levels, strategy, bias, clean != 0);
        1
    })
}

// ------------------------------------------------------------------ GPU

#[no_mangle]
pub unsafe extern "C" fn thorium_gpu_function_names(out: *mut u8, cap: i32) -> i32 {
    copy_str(&gpu::function_names(), out, cap)
}

#[no_mangle]
pub unsafe extern "C" fn thorium_gpu_init(addresses: *const i64, count: i32) -> i32 {
    guard(-1, || {
        let a: Vec<usize> = sl(addresses, count.max(0) as usize).iter().map(|&v| v as usize).collect();
        gpu::init(&a)
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_gpu_last_error(out: *mut u8, cap: i32) -> i32 {
    match gpu::get() {
        Some(g) => copy_str(&g.error, out, cap),
        None => copy_str("GPU code not started", out, cap),
    }
}

#[no_mangle]
pub unsafe extern "C" fn thorium_gpu_cpu_timings(out: *mut f64) {
    if let Some(g) = gpu::get() {
        let o = sl_mut(out, 5);
        o.copy_from_slice(&g.timings);
        g.timings = [0.0; 5];
    }
}

#[no_mangle]
pub unsafe extern "C" fn thorium_gpu_profiler_begin_frame(out: *mut f64) -> i32 {
    guard(0, || match gpu::get() {
        Some(g) => gpu::profiler::begin_frame(g, sl_mut(out, 160)),
        None => 0,
    })
}

/// Hands queued work to the driver now (glFlush).
#[no_mangle]
pub unsafe extern "C" fn thorium_gpu_flush() {
    if let Some(g) = gpu::get() {
        (g.gl.glFlush)();
    }
}

#[no_mangle]
pub unsafe extern "C" fn thorium_gpu_profiler_mark(label: i32) {
    guard((), || {
        if let Some(g) = gpu::get() {
            gpu::profiler::mark(g, label);
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_gpu_get_integers(pname: i32, out: *mut i32, count: i32) {
    if let Some(g) = gpu::get() {
        let mut buf = vec![0i32; (count.max(0) as usize).max(16)];
        (g.gl.glGetIntegerv)(pname as u32, buf.as_mut_ptr());
        sl_mut(out, count.max(0) as usize).copy_from_slice(&buf[..count.max(0) as usize]);
    }
}

#[no_mangle]
pub unsafe extern "C" fn thorium_gpu_renderer(out: *mut u8, cap: i32) -> i32 {
    let Some(g) = gpu::get() else { return 0 };
    let p = (g.gl.glGetString)(gpu::gl::RENDERER);
    if p.is_null() {
        return 0;
    }
    let s = std::ffi::CStr::from_ptr(p as *const std::ffi::c_char).to_string_lossy();
    copy_str(&s, out, cap)
}

// ------------------------------------------------------------------ macOS VSync

#[cfg(target_os = "macos")]
#[no_mangle]
pub unsafe extern "C" fn thorium_mac_swap_interval(want: i32) -> i32 {
    use std::ffi::c_void;
    extern "C" {
        fn dlsym(handle: *mut c_void, symbol: *const std::ffi::c_char) -> *mut c_void;
    }
    const RTLD_DEFAULT: *mut c_void = -2isize as *mut c_void;
    const SWAP_INTERVAL: i32 = 222;
    let get_ctx = dlsym(RTLD_DEFAULT, b"CGLGetCurrentContext\0".as_ptr() as *const _);
    let set = dlsym(RTLD_DEFAULT, b"CGLSetParameter\0".as_ptr() as *const _);
    let get = dlsym(RTLD_DEFAULT, b"CGLGetParameter\0".as_ptr() as *const _);
    if get_ctx.is_null() || set.is_null() || get.is_null() {
        return -1;
    }
    let get_ctx: extern "C" fn() -> *mut c_void = std::mem::transmute(get_ctx);
    let set: extern "C" fn(*mut c_void, i32, *const i32) -> i32 = std::mem::transmute(set);
    let get: extern "C" fn(*mut c_void, i32, *mut i32) -> i32 = std::mem::transmute(get);
    let ctx = get_ctx();
    if ctx.is_null() {
        return -1;
    }
    set(ctx, SWAP_INTERVAL, &want);
    let mut now = -1;
    if get(ctx, SWAP_INTERVAL, &mut now) != 0 {
        return -1;
    }
    now
}

#[cfg(not(target_os = "macos"))]
#[no_mangle]
pub extern "C" fn thorium_mac_swap_interval(_want: i32) -> i32 {
    -1
}

/// Puts the threads that can wait behind those that draw; returns how many there are.
#[no_mangle]
pub extern "C" fn thorium_calm_threads() -> i32 {
    guard(0, threads::calm)
}

/// Runs the calling thread behind the game's own threads when the processor is busy.
#[no_mangle]
pub unsafe extern "C" fn thorium_background_thread() {
    #[cfg(target_os = "macos")]
    {
        extern "C" {
            fn pthread_set_qos_class_self_np(class: u32, relative: i32) -> i32;
        }
        const UTILITY: u32 = 0x11;
        pthread_set_qos_class_self_np(UTILITY, 0);
    }
    #[cfg(target_os = "linux")]
    {
        extern "C" {
            fn setpriority(which: u32, who: u32, priority: i32) -> i32;
        }
        // PRIO_PROCESS with 0 means the calling thread on Linux.
        setpriority(0, 0, 5);
    }
    #[cfg(target_os = "windows")]
    {
        extern "system" {
            fn GetCurrentThread() -> isize;
            fn SetThreadPriority(thread: isize, priority: i32) -> i32;
        }
        const BELOW_NORMAL: i32 = -1;
        SetThreadPriority(GetCurrentThread(), BELOW_NORMAL);
    }
}
