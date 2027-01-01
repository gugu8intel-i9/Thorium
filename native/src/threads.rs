//! Lets the threads that draw go first. Java's own thread priorities do nothing on macOS and Linux, and its
//! compiler's threads can't be reached from Java at all, so this finds threads by name and asks the system.

/// Work that can wait a moment: Java's compiler, and loading and building the world.
const CAN_WAIT: [&str; 5] = ["C1 Comp", "C2 Comp", "IO-Worker", "Worker-Main", "Thorium Chunk"];

/// Whether a thread with this name can wait for the ones that draw.
fn can_wait(name: &str) -> bool {
    CAN_WAIT.iter().any(|start| name.starts_with(start))
}

/// Puts every thread that can wait behind the rest, and returns how many there are. Threads come and go, so
/// this is called again and again.
#[cfg(target_os = "linux")]
pub fn calm() -> i32 {
    extern "C" {
        fn setpriority(which: u32, who: u32, priority: i32) -> i32;
    }
    const PRIO_PROCESS: u32 = 0;
    const LOWEST: i32 = 19;
    let Ok(threads) = std::fs::read_dir("/proc/self/task") else { return 0 };
    let mut calmed = 0;
    for thread in threads.flatten() {
        let name = std::fs::read_to_string(thread.path().join("comm")).unwrap_or_default();
        let id = thread.file_name().to_str().and_then(|id| id.parse().ok());
        if let (true, Some(id)) = (can_wait(&name), id) {
            // On Linux this is for the one thread with that number.
            calmed += i32::from(unsafe { setpriority(PRIO_PROCESS, id, LOWEST) } == 0);
        }
    }
    calmed
}

#[cfg(target_os = "macos")]
pub fn calm() -> i32 {
    use std::ffi::{c_char, c_void, CStr};
    #[repr(C)]
    struct SchedParam {
        priority: i32,
        opaque: [u8; 4],
    }
    extern "C" {
        static mach_task_self_: u32;
        fn task_threads(task: u32, list: *mut *mut u32, count: *mut u32) -> i32;
        fn mach_port_deallocate(task: u32, name: u32) -> i32;
        fn vm_deallocate(task: u32, address: usize, size: usize) -> i32;
        fn pthread_from_mach_thread_np(thread: u32) -> *mut c_void;
        fn pthread_getname_np(thread: *mut c_void, name: *mut c_char, len: usize) -> i32;
        fn pthread_setschedparam(thread: *mut c_void, policy: i32, param: *const SchedParam) -> i32;
        fn sched_get_priority_min(policy: i32) -> i32;
    }
    const SCHED_OTHER: i32 = 1;
    let mut calmed = 0;
    unsafe {
        let task = mach_task_self_;
        let (mut list, mut count) = (std::ptr::null_mut(), 0);
        if task_threads(task, &mut list, &mut count) != 0 {
            return 0;
        }
        let lowest = SchedParam { priority: sched_get_priority_min(SCHED_OTHER), opaque: [0; 4] };
        for i in 0..count as usize {
            let port = *list.add(i);
            let thread = pthread_from_mach_thread_np(port);
            let mut name = [0 as c_char; 64];
            if !thread.is_null()
                && pthread_getname_np(thread, name.as_mut_ptr(), name.len()) == 0
                && can_wait(&CStr::from_ptr(name.as_ptr()).to_string_lossy())
            {
                calmed += i32::from(pthread_setschedparam(thread, SCHED_OTHER, &lowest) == 0);
            }
            mach_port_deallocate(task, port);
        }
        vm_deallocate(task, list as usize, count as usize * size_of::<u32>());
    }
    calmed
}

#[cfg(target_os = "windows")]
pub fn calm() -> i32 {
    use std::ffi::c_void;
    #[repr(C)]
    struct ThreadEntry {
        size: u32,
        usage: u32,
        thread: u32,
        process: u32,
        base_priority: i32,
        delta_priority: i32,
        flags: u32,
    }
    type Describe = unsafe extern "system" fn(isize, *mut *mut u16) -> i32;
    extern "system" {
        fn CreateToolhelp32Snapshot(flags: u32, process: u32) -> isize;
        fn Thread32First(snapshot: isize, entry: *mut ThreadEntry) -> i32;
        fn Thread32Next(snapshot: isize, entry: *mut ThreadEntry) -> i32;
        fn GetCurrentProcessId() -> u32;
        fn OpenThread(access: u32, inherit: i32, id: u32) -> isize;
        fn SetThreadPriority(thread: isize, priority: i32) -> i32;
        fn CloseHandle(handle: isize) -> i32;
        fn GetModuleHandleA(name: *const u8) -> isize;
        fn GetProcAddress(module: isize, name: *const u8) -> *const c_void;
        fn LocalFree(memory: *mut u16) -> *mut u16;
    }
    const ALL_THREADS: u32 = 4;
    const SET_AND_QUERY: u32 = 0x0020 | 0x0800;
    const LOWEST: i32 = -2;
    const INVALID: isize = -1;
    let mut calmed = 0;
    unsafe {
        // Only Windows 10 and later know thread names.
        let describe = GetProcAddress(GetModuleHandleA(c"kernel32.dll".as_ptr().cast()), c"GetThreadDescription".as_ptr().cast());
        let snapshot = CreateToolhelp32Snapshot(ALL_THREADS, 0);
        if describe.is_null() || snapshot == INVALID {
            return 0;
        }
        let describe: Describe = std::mem::transmute(describe);
        let mut entry: ThreadEntry = std::mem::zeroed();
        entry.size = size_of::<ThreadEntry>() as u32;
        let mut more = Thread32First(snapshot, &mut entry);
        while more != 0 {
            let thread = if entry.process == GetCurrentProcessId() { OpenThread(SET_AND_QUERY, 0, entry.thread) } else { 0 };
            if thread != 0 {
                let mut text = std::ptr::null_mut();
                if describe(thread, &mut text) >= 0 && !text.is_null() {
                    let len = (0..).take_while(|&i| *text.add(i) != 0).count();
                    if can_wait(&String::from_utf16_lossy(std::slice::from_raw_parts(text, len))) {
                        calmed += i32::from(SetThreadPriority(thread, LOWEST) != 0);
                    }
                    LocalFree(text);
                }
                CloseHandle(thread);
            }
            more = Thread32Next(snapshot, &mut entry);
        }
        CloseHandle(snapshot);
    }
    calmed
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_background_work_waits() {
        for name in ["C2 CompilerThread0", "C2 CompilerThre", "IO-Worker-3", "Worker-Main-1", "Thorium Chunk Builder 2"] {
            assert!(can_wait(name), "{name}");
        }
        for name in ["Render thread", "Server thread", "ZWorkerYoung#0", "main", ""] {
            assert!(!can_wait(name), "{name}");
        }
    }

    #[cfg(target_os = "linux")]
    #[test]
    fn a_waiting_thread_gets_the_lowest_priority() {
        extern "C" {
            fn getpriority(which: u32, who: u32) -> i32;
        }
        let (ready, started) = std::sync::mpsc::channel();
        let (finish, done) = std::sync::mpsc::channel::<()>();
        let worker = std::thread::Builder::new()
            .name("IO-Worker-1".into())
            .spawn(move || {
                ready.send(()).unwrap();
                done.recv().unwrap();
                unsafe { getpriority(0, 0) }
            })
            .unwrap();
        started.recv().unwrap();
        assert!(calm() >= 1);
        finish.send(()).unwrap();
        assert_eq!(worker.join().unwrap(), 19);
        assert_eq!(unsafe { getpriority(0, 0) }, 0);
    }
}
