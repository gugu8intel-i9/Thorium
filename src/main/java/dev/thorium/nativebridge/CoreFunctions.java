package dev.thorium.nativebridge;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/** The Rust functions behind {@link NativeCore}. */
final class CoreFunctions {
  private static final ValueLayout INT = ValueLayout.JAVA_INT;
  private static final ValueLayout LONG = ValueLayout.JAVA_LONG;
  private static final ValueLayout ADDR = ValueLayout.ADDRESS;
  static final MethodHandle ABI_VERSION =
      NativeLibrary.link("thorium_abi_version", FunctionDescriptor.of(INT));
  static final MethodHandle BACKGROUND_THREAD =
      NativeLibrary.link("thorium_background_thread", FunctionDescriptor.ofVoid());
  static final MethodHandle CALM_THREADS =
      NativeLibrary.link("thorium_calm_threads", FunctionDescriptor.of(INT));
  static final MethodHandle VISGRAPH =
      NativeLibrary.linkHeap("thorium_visgraph", FunctionDescriptor.of(LONG, ADDR));
  static final MethodHandle GREEDY_MERGE =
      NativeLibrary.linkHeap("thorium_greedy_merge", FunctionDescriptor.of(INT, ADDR, ADDR));
  static final MethodHandle SET_MERGE_FACES =
      NativeLibrary.link("thorium_set_merge_faces", FunctionDescriptor.ofVoid(INT));
  static final MethodHandle RADIX_SORT =
      NativeLibrary.linkHeap("thorium_radix_sort_desc", FunctionDescriptor.ofVoid(ADDR, INT, ADDR));
  static final MethodHandle LZ4_COMPRESS =
      NativeLibrary.linkHeap(
          "thorium_lz4_compress", FunctionDescriptor.of(INT, ADDR, INT, ADDR, INT));
  static final MethodHandle LZ4_BOUND =
      NativeLibrary.link("thorium_lz4_bound", FunctionDescriptor.of(INT, INT));
  static final MethodHandle LZ4_DECOMPRESS =
      NativeLibrary.linkHeap(
          "thorium_lz4_decompress", FunctionDescriptor.of(INT, ADDR, INT, ADDR, INT));
  static final MethodHandle PYRAMID_BUILD =
      NativeLibrary.linkHeap(
          "thorium_pyramid_build", FunctionDescriptor.ofVoid(ADDR, INT, ADDR, ADDR, ADDR, INT));
  static final MethodHandle RASTER =
      NativeLibrary.linkHeap(
          "thorium_raster",
          FunctionDescriptor.of(INT, ADDR, INT, INT, ADDR, ADDR, INT, ADDR, ADDR, INT, ADDR));
  static final MethodHandle CULL_SECTIONS =
      NativeLibrary.linkHeap(
          "thorium_cull_sections_tight",
          FunctionDescriptor.of(
              INT, ADDR, INT, ADDR, ADDR, ADDR, INT, ADDR, ADDR, INT, ADDR, ADDR, ADDR, ADDR, INT,
              ADDR));
  static final MethodHandle CULL_BOXES =
      NativeLibrary.linkHeap(
          "thorium_cull_boxes",
          FunctionDescriptor.of(
              INT, ADDR, INT, ADDR, ADDR, ADDR, INT, ADDR, ADDR, INT, ADDR, INT, ADDR));
  static final MethodHandle MESH_BLOCKS =
      NativeLibrary.linkHeap(
          "thorium_mesh_blocks",
          FunctionDescriptor.of(
              INT, ADDR, INT, ADDR, INT, ADDR, ADDR, ADDR, ADDR, INT, ADDR, ADDR, ADDR, INT, INT));

  private CoreFunctions() {}
}
