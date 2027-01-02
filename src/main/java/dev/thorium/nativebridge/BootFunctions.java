package dev.thorium.nativebridge;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/** The Rust functions that help the game start. */
public final class BootFunctions {
  private static final ValueLayout INT = ValueLayout.JAVA_INT;
  private static final MethodHandle MIPS =
      NativeLibrary.linkHeap(
          "thorium_mips",
          FunctionDescriptor.of(
              INT, ValueLayout.ADDRESS, INT, INT, INT, INT, ValueLayout.JAVA_FLOAT, INT));

  private BootFunctions() {}

  /** What Rust needs to know about a texture. */
  public record Texture(int width, int height, int strategy, float bias, boolean clean) {}

  /** Fills the smaller sizes of a texture; {@code pixels} has the address of every size. */
  public static void mips(long[] pixels, Texture texture) {
    int done =
        NativeLibrary.call(() ->
            (int)
                MIPS.invokeExact(
                    MemorySegment.ofArray(pixels),
                    pixels.length,
                    texture.width,
                    texture.height,
                    texture.strategy,
                    texture.bias,
                    texture.clean ? 1 : 0));
    if (done == 0) {
      throw new IllegalStateException("no smaller sizes of a texture");
    }
  }
}
