package dev.thorium.nativebridge;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/** The Rust functions behind {@link NativeCore}. */
final class CoreFunctions {
  private static final ValueLayout INT = ValueLayout.JAVA_INT;
  private static final ValueLayout ADDR = ValueLayout.ADDRESS;
  static final MethodHandle ABI_VERSION =
      NativeLibrary.link("thorium_abi_version", FunctionDescriptor.of(INT));
  static final MethodHandle BACKGROUND_THREAD =
      NativeLibrary.link("thorium_background_thread", FunctionDescriptor.ofVoid());
  static final MethodHandle CALM_THREADS =
      NativeLibrary.link("thorium_calm_threads", FunctionDescriptor.of(INT));
  static final MethodHandle SET_MERGE_FACES =
      NativeLibrary.link("thorium_set_merge_faces", FunctionDescriptor.ofVoid(INT));
  static final MethodHandle LZ4_COMPRESS =
      NativeLibrary.linkHeap(
          "thorium_lz4_compress", FunctionDescriptor.of(INT, ADDR, INT, ADDR, INT));
  static final MethodHandle LZ4_BOUND =
      NativeLibrary.link("thorium_lz4_bound", FunctionDescriptor.of(INT, INT));
  static final MethodHandle LZ4_DECOMPRESS =
      NativeLibrary.linkHeap(
          "thorium_lz4_decompress", FunctionDescriptor.of(INT, ADDR, INT, ADDR, INT));

  private CoreFunctions() {}
}
