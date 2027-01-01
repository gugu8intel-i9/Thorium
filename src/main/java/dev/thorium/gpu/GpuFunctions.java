package dev.thorium.gpu;

import dev.thorium.nativebridge.NativeLibrary;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/** The Rust functions behind {@link Gpu}. */
final class GpuFunctions {
  private static final ValueLayout INT = ValueLayout.JAVA_INT;
  private static final ValueLayout LONG = ValueLayout.JAVA_LONG;
  private static final ValueLayout ADDR = ValueLayout.ADDRESS;
  private static final FunctionDescriptor UPLOAD = FunctionDescriptor.ofVoid(INT, LONG, ADDR, LONG);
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
  static final MethodHandle FLUSH =
      NativeLibrary.link("thorium_gpu_flush", FunctionDescriptor.ofVoid());
  static final MethodHandle ARENA_CREATE =
      NativeLibrary.link("thorium_arena_create", FunctionDescriptor.of(INT, LONG, INT));
  static final MethodHandle ARENA_BUFFER =
      NativeLibrary.link("thorium_arena_buffer", FunctionDescriptor.of(INT, INT));
  static final MethodHandle ARENA_TEXTURE =
      NativeLibrary.link("thorium_arena_texture", FunctionDescriptor.of(INT, INT));
  static final MethodHandle ARENA_GROW =
      NativeLibrary.link("thorium_arena_grow", FunctionDescriptor.ofVoid(INT, LONG, LONG));
  static final MethodHandle ARENA_GROW_BEGIN =
      NativeLibrary.link("thorium_arena_grow_begin", FunctionDescriptor.ofVoid(INT, LONG));
  static final MethodHandle ARENA_GROW_STEP =
      NativeLibrary.link("thorium_arena_grow_step", FunctionDescriptor.of(INT, INT, LONG));
  static final MethodHandle ARENA_FILL =
      NativeLibrary.link(
          "thorium_arena_fill", FunctionDescriptor.ofVoid(INT, LONG, LONG, INT, INT));
  static final MethodHandle ARENA_UPLOAD = NativeLibrary.link("thorium_arena_upload", UPLOAD);
  static final MethodHandle MIRROR_UPLOAD =
      NativeLibrary.linkHeap(
          "thorium_mirror_upload",
          FunctionDescriptor.ofVoid(INT, LONG, INT, ADDR, LONG, ADDR, ADDR, INT));
  static final MethodHandle ARENA_UPLOAD_HEAP =
      NativeLibrary.linkHeap("thorium_arena_upload", UPLOAD);
  static final MethodHandle ARENA_DESTROY =
      NativeLibrary.link("thorium_arena_destroy", FunctionDescriptor.ofVoid(INT));
  static final MethodHandle GET_INTEGERS =
      NativeLibrary.linkHeap("thorium_gpu_get_integers", FunctionDescriptor.ofVoid(INT, ADDR, INT));
  static final MethodHandle RENDERER =
      NativeLibrary.linkHeap("thorium_gpu_renderer", FunctionDescriptor.of(INT, ADDR, INT));
  static final MethodHandle HIZ_CAPTURE =
      NativeLibrary.link("thorium_hiz_capture", FunctionDescriptor.of(INT, INT, INT, INT));
  static final MethodHandle HIZ_POLL =
      NativeLibrary.linkHeap("thorium_hiz_poll", FunctionDescriptor.of(INT, ADDR, INT, ADDR));
  static final MethodHandle HIZ_RESET =
      NativeLibrary.link("thorium_hiz_reset", FunctionDescriptor.ofVoid());
  static final MethodHandle TERRAIN_CREATE =
      NativeLibrary.link("thorium_terrain_create", FunctionDescriptor.of(INT));
  static final MethodHandle TERRAIN_CREATE_CULLING =
      NativeLibrary.link("thorium_terrain_create_culling", FunctionDescriptor.of(INT));
  static final MethodHandle TERRAIN_UPLOAD_COMMANDS =
      NativeLibrary.link("thorium_terrain_upload_commands", FunctionDescriptor.ofVoid(ADDR, INT));
  static final MethodHandle TERRAIN_CULLING_PREPARE =
      NativeLibrary.linkHeap(
          "thorium_terrain_culling_prepare", FunctionDescriptor.ofVoid(ADDR, INT, INT, ADDR, ADDR));
  static final MethodHandle TERRAIN_RENDER =
      NativeLibrary.link(
          "thorium_terrain_render", FunctionDescriptor.of(INT, ADDR, ADDR, ADDR, INT, ADDR, INT));
  static final MethodHandle TERRAIN_DESTROY =
      NativeLibrary.link("thorium_terrain_destroy", FunctionDescriptor.ofVoid());

  private GpuFunctions() {}
}
