package dev.thorium.gpu;

import dev.thorium.nativebridge.NativeLibrary;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/** The Rust functions behind {@link Gpu}. */
final class GpuFunctions {
  private static final ValueLayout INT = ValueLayout.JAVA_INT;
  private static final ValueLayout ADDR = ValueLayout.ADDRESS;
  static final MethodHandle FUNCTION_NAMES =
      NativeLibrary.linkHeap("thorium_gpu_function_names", FunctionDescriptor.of(INT, ADDR, INT));
  static final MethodHandle INIT =
      NativeLibrary.linkHeap("thorium_gpu_init", FunctionDescriptor.of(INT, ADDR, INT));
  static final MethodHandle LAST_ERROR =
      NativeLibrary.linkHeap("thorium_gpu_last_error", FunctionDescriptor.of(INT, ADDR, INT));
  static final MethodHandle CPU_TIMINGS =
      NativeLibrary.link("thorium_gpu_cpu_timings", FunctionDescriptor.ofVoid(ADDR));
  static final MethodHandle PROFILER_BEGIN =
      NativeLibrary.link("thorium_gpu_profiler_begin_frame", FunctionDescriptor.of(INT, ADDR));
  static final MethodHandle PROFILER_MARK =
      NativeLibrary.link("thorium_gpu_profiler_mark", FunctionDescriptor.ofVoid(INT));
  static final MethodHandle PART_DONE =
      NativeLibrary.link("thorium_gpu_part_done", FunctionDescriptor.ofVoid());
  static final MethodHandle GET_INTEGERS =
      NativeLibrary.linkHeap("thorium_gpu_get_integers", FunctionDescriptor.ofVoid(INT, ADDR, INT));
  static final MethodHandle RENDERER =
      NativeLibrary.linkHeap("thorium_gpu_renderer", FunctionDescriptor.of(INT, ADDR, INT));

  private GpuFunctions() {}
}
