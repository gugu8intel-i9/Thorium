//! Thorium native core: the C functions Java calls through the foreign function API.
//! Every exported function is safe to call with the arguments NativeCore.java / Gpu.java pass.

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

use std::cell::RefCell;
use std::ffi::c_void;
use std::slice;
use std::sync::atomic::Ordering;

const ABI_VERSION: i32 = 13;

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
pub unsafe extern "C" fn thorium_visgraph(free: *const i32) -> i64 {
    guard(0x0F_FFFF_FFFF, || kernels::visgraph(sl(free, 256)) as i64)
}

#[no_mangle]
pub unsafe extern "C" fn thorium_greedy_merge(keys: *const i64, out: *mut i32) -> i32 {
    guard(0, || {
        let keys = sl(keys, 256);
        let out = sl_mut(out, 1280);
        let mut n = 0usize;
        kernels::greedy_merge(keys, |u, v, w, h, cell| {
            let o = n * 5;
            out[o..o + 5].copy_from_slice(&[u, v, w, h, cell as i32]);
            n += 1;
        });
        n as i32
    })
}

#[no_mangle]
pub extern "C" fn thorium_set_merge_faces(merge: i32) {
    kernels::MERGE_FACES.store(merge != 0, Ordering::Relaxed);
}

#[no_mangle]
pub unsafe extern "C" fn thorium_radix_sort_desc(keys: *const f32, n: i32, out: *mut i32) {
    guard((), || {
        let n = n.max(0) as usize;
        kernels::radix_sort_desc(sl(keys, n), sl_mut(out, n));
    })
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

#[no_mangle]
pub unsafe extern "C" fn thorium_pyramid_build(
    data: *mut f32,
    len: i32,
    widths: *const i32,
    heights: *const i32,
    offsets: *const i32,
    levels: i32,
) {
    guard((), || {
        let l = levels.max(0) as usize;
        kernels::pyramid_build(sl_mut(data, len.max(0) as usize), sl(widths, l), sl(heights, l), sl(offsets, l));
    })
}

unsafe fn pyramid<'a>(
    data: *const f32,
    len: i32,
    widths: *const i32,
    heights: *const i32,
    offsets: *const i32,
    levels: i32,
    matrix: *const f32,
    zero_to_one: i32,
) -> cull::Pyramid<'a> {
    let l = levels.max(0) as usize;
    cull::Pyramid {
        data: sl(data, len.max(0) as usize),
        widths: sl(widths, l),
        heights: sl(heights, l),
        offsets: sl(offsets, l),
        m: sl(matrix, 16),
        zero_to_one: zero_to_one != 0,
    }
}

#[no_mangle]
pub unsafe extern "C" fn thorium_cull_sections(
    data: *const f32,
    len: i32,
    widths: *const i32,
    heights: *const i32,
    offsets: *const i32,
    levels: i32,
    matrix: *const f32,
    params: *const f64,
    zero_to_one: i32,
    sections: *const i32,
    count: i32,
    out: *mut u8,
) -> i32 {
    guard(0, || {
        let p = pyramid(data, len, widths, heights, offsets, levels, matrix, zero_to_one);
        let params = sl(params, 7);
        let n = count.max(0) as usize;
        let s = sl(sections, n * 3);
        let out = sl_mut(out, n);
        let mut hidden = 0;
        for i in 0..n {
            let x = s[i * 3] as f64 * 16.0;
            let y = s[i * 3 + 1] as f64 * 16.0;
            let z = s[i * 3 + 2] as f64 * 16.0;
            let mut flags = cull::face_mask(x, y, z, params[3], params[4], params[5]);
            if p.occluded_near(params, [x, y, z, x + 16.0, y + 16.0, z + 16.0]) {
                flags |= 128;
                hidden += 1;
            }
            out[i] = flags as u8;
        }
        hidden
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_cull_boxes(
    data: *const f32,
    len: i32,
    widths: *const i32,
    heights: *const i32,
    offsets: *const i32,
    levels: i32,
    matrix: *const f32,
    params: *const f64,
    zero_to_one: i32,
    boxes: *const f64,
    count: i32,
    out: *mut u8,
) -> i32 {
    guard(0, || {
        let p = pyramid(data, len, widths, heights, offsets, levels, matrix, zero_to_one);
        let params = sl(params, 7);
        let n = count.max(0) as usize;
        let b = sl(boxes, n * 6);
        let out = sl_mut(out, n);
        let mut hidden = 0;
        for i in 0..n {
            let o = i * 6;
            let occluded = p.occluded_near(params, [b[o], b[o + 1], b[o + 2], b[o + 3], b[o + 4], b[o + 5]]);
            out[i] = occluded as u8;
            hidden += occluded as i32;
        }
        hidden
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_cull_sections_tight(
    data: *const f32,
    len: i32,
    widths: *const i32,
    heights: *const i32,
    offsets: *const i32,
    levels: i32,
    matrix: *const f32,
    params: *const f64,
    zero_to_one: i32,
    sections: *const i32,
    all_boxes: *const f32,
    group_boxes: *const u8,
    frustum: *const f32,
    count: i32,
    out: *mut i64,
) -> i32 {
    guard(0, || {
        let n = count.max(0) as usize;
        let out = sl_mut(out, n);
        let p = pyramid(data, len, widths, heights, offsets, levels, matrix, zero_to_one);
        let pyr = if levels > 0 { Some(&p) } else { None };
        cull::cull_tight(
            pyr,
            sl(params, 7),
            sl(sections, n * 3),
            sl(all_boxes, n * 6),
            sl(group_boxes, n * 288),
            sl(frustum, 16),
            out,
        );
        out.iter().filter(|&&m| m == cull::OCCLUDED as i64).count() as i32
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_raster(
    depth: *mut f32,
    width: i32,
    height: i32,
    matrix: *const f32,
    camera: *const f64,
    zero_to_one: i32,
    sections: *const i32,
    starts: *const i32,
    count: i32,
    faces: *const u32,
) -> i32 {
    guard(0, || {
        let n = count.max(0) as usize;
        let starts = sl(starts, n + 1);
        let (width, height) = (width.max(0) as usize, height.max(0) as usize);
        let mut t = raster::Target { depth: sl_mut(depth, width * height), width, height, zero_to_one: zero_to_one != 0 };
        let c = sl(camera, 3);
        raster::draw(&mut t, sl(matrix, 16), [c[0], c[1], c[2]], sl(sections, n * 3), starts, sl(faces, starts[n].max(0) as usize))
    })
}

thread_local! {
    static KERNEL: RefCell<mesh::Kernel> = RefCell::new(mesh::Kernel::new());
}

#[no_mangle]
pub unsafe extern "C" fn thorium_mesh_blocks(
    cells: *const i32,
    cell_count: i32,
    quads: *const i32,
    quad_count: i32,
    flags: *const i32,
    light: *const u8,
    shade: *const f32,
    fluids: *const i32,
    fluid_count: i32,
    fluid_group: *const i32,
    fluid_height: *const f32,
    out: *mut i32,
    out_len: i32,
    lod: i32,
) -> i32 {
    guard(-1, || {
        let cc = cell_count.max(0) as usize;
        let fc = fluid_count.max(0) as usize;
        let inputs = mesh::Inputs {
            cells: sl(cells, cc * 16),
            quads: sl(quads, quad_count.max(0) as usize * 32),
            flags: sl(flags, 5832),
            light: sl(light, 5832),
            shade: sl(shade, 6),
            fluids: sl(fluids, fc * 24),
            group: sl(fluid_group, 5832),
            height: sl(fluid_height, 5832),
        };
        let out = sl_mut(out, out_len.max(0) as usize);
        KERNEL.with(|k| k.borrow_mut().run(&inputs, cc, fc, out, lod != 0))
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_graph_walk(
    nodes: *const u8,
    scratch: *mut u8,
    used: i32,
    planes: *const f32,
    start: i32,
    frame: i32,
    cam_section: *const i32,
    cam_pos: *const f64,
    render_distance: i32,
    cave_culling: i32,
    out: *mut i32,
    capacity: i32,
) -> i32 {
    guard(0, || {
        graph::walk(nodes, scratch, used, planes, start, frame, cam_section, cam_pos, render_distance, cave_culling != 0, out, capacity)
    })
}

// ------------------------------------------------------------------ world generation (not in this build)

#[no_mangle]
pub unsafe extern "C" fn thorium_wg_create(_text: *const u8, _len: i64, error: *mut u8, cap: i32) -> i64 {
    if !error.is_null() && cap > 0 {
        let msg = b"not in this version of the native core\0";
        let n = msg.len().min(cap as usize);
        std::ptr::copy_nonoverlapping(msg.as_ptr(), error, n);
        *error.add(n - 1) = 0;
    }
    0
}

#[no_mangle]
pub extern "C" fn thorium_wg_fill(_handle: i64, _x: i32, _z: i32, _out: *mut c_void, _len: i64) -> i32 {
    -1
}

#[no_mangle]
pub extern "C" fn thorium_wg_destroy(_handle: i64) {}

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

#[no_mangle]
pub unsafe extern "C" fn thorium_arena_create(bytes: i64, format: i32) -> i32 {
    guard(-1, || gpu::get().map_or(-1, |g| g.arena_create(bytes, format as u32)))
}

#[no_mangle]
pub unsafe extern "C" fn thorium_arena_buffer(handle: i32) -> i32 {
    gpu::get().and_then(|g| g.arena(handle).map(|a| a.buffer as i32)).unwrap_or(0)
}

#[no_mangle]
pub unsafe extern "C" fn thorium_arena_texture(handle: i32) -> i32 {
    gpu::get().and_then(|g| g.arena(handle).map(|a| a.texture as i32)).unwrap_or(0)
}

#[no_mangle]
pub unsafe extern "C" fn thorium_arena_grow(handle: i32, old_bytes: i64, new_bytes: i64) {
    guard((), || {
        if let Some(g) = gpu::get() {
            g.arena_grow(handle, old_bytes, new_bytes)
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_arena_grow_begin(handle: i32, new_bytes: i64) {
    guard((), || {
        if let Some(g) = gpu::get() {
            g.arena_grow_begin(handle, new_bytes)
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_arena_grow_step(handle: i32, max_bytes: i64) -> i32 {
    guard(0, || gpu::get().map_or(0, |g| g.arena_grow_step(handle, max_bytes) as i32))
}

#[no_mangle]
pub unsafe extern "C" fn thorium_arena_fill(handle: i32, offset_units: i64, units: i64, unit_bytes: i32, word: i32) {
    guard((), || {
        if let Some(g) = gpu::get() {
            g.arena_fill(handle, offset_units, units, unit_bytes, word)
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_arena_upload(handle: i32, offset: i64, data: *const c_void, bytes: i64) {
    guard((), || {
        if let Some(g) = gpu::get() {
            g.arena_upload(handle, offset, data, bytes)
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_mirror_upload(
    handle: i32,
    byte_offset: i64,
    kind: i32,
    quads: *const u32,
    units: i64,
    origin: *const i32,
    materials: *const f32,
    material_floats: i32,
) {
    guard((), || {
        let Some(g) = gpu::get() else { return };
        let units = units.max(0) as usize;
        let texels = if kind <= 1 { units } else { units * 2 };
        let src = sl(quads, texels * 4);
        let o = sl(origin, 4);
        let mut out = std::mem::take(&mut g.vertex_scratch);
        out.clear();
        gpu::mirror::convert(kind, src, units, [o[0], o[1], o[2], o[3]], sl(materials, material_floats.max(0) as usize), &mut out);
        g.arena_upload(handle, byte_offset, out.as_ptr() as *const c_void, out.len() as i64 * 4);
        g.vertex_scratch = out;
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_arena_destroy(handle: i32) {
    if let Some(g) = gpu::get() {
        g.arena_destroy(handle)
    }
}

#[no_mangle]
pub unsafe extern "C" fn thorium_hiz_capture(depth: i32, width: i32, height: i32) -> i32 {
    guard(-1, || gpu::get().map_or(-1, |g| gpu::hiz::capture(g, depth as u32, width, height)))
}

#[no_mangle]
pub unsafe extern "C" fn thorium_hiz_poll(out: *mut f32, len: i32, info: *mut i32) -> i32 {
    guard(0, || {
        gpu::get().map_or(0, |g| gpu::hiz::poll(g, sl_mut(out, len.max(0) as usize), sl_mut(info, 3)) as i32)
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_hiz_reset() {
    if let Some(g) = gpu::get() {
        gpu::hiz::reset(g)
    }
}

#[no_mangle]
pub unsafe extern "C" fn thorium_terrain_create() -> i32 {
    guard(-1, || gpu::get().map_or(-1, |g| gpu::terrain::create(g)))
}

#[no_mangle]
pub unsafe extern "C" fn thorium_terrain_create_culling() -> i32 {
    if let Some(g) = gpu::get() {
        g.error = "GPU culling isn't in this version of the native core".into();
    }
    -1
}

#[no_mangle]
pub unsafe extern "C" fn thorium_terrain_upload_commands(data: *const i32, ints: i32) {
    guard((), || {
        if let Some(g) = gpu::get() {
            gpu::terrain::upload_commands(g, data, ints)
        }
    })
}

#[no_mangle]
pub extern "C" fn thorium_terrain_culling_prepare(_slots: *const i32, _count: i32, _cap: i32, _vp: *const f32, _cam: *const f64) {}

#[no_mangle]
pub unsafe extern "C" fn thorium_terrain_render(
    ints: *const i32,
    floats: *const f32,
    commands: *const i32,
    command_ints: i32,
    segments: *const i32,
    segment_count: i32,
) -> i32 {
    guard(-1, || {
        let Some(g) = gpu::get() else { return -1 };
        gpu::terrain::render(g, sl(ints, 73), sl(floats, 20), commands, command_ints, sl(segments, segment_count.max(0) as usize))
    })
}

#[no_mangle]
pub unsafe extern "C" fn thorium_terrain_destroy() {
    if let Some(g) = gpu::get() {
        gpu::terrain::destroy(g)
    }
}

// ------------------------------------------------------------------ macOS VSync

#[cfg(target_os = "macos")]
#[no_mangle]
pub unsafe extern "C" fn thorium_mac_swap_interval(want: i32) -> i32 {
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
