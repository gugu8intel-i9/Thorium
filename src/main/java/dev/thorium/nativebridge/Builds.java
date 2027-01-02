package dev.thorium.nativebridge;

import dev.thorium.mesh.MeshInput;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/** The core's side of the builder threads: turns what they read into meshes. */
public final class Builds {
  /** Nothing is left to do, a whole mesh is needed, or the simpler one for far away. */
  public enum Need {
    NOTHING,
    MESH,
    SIMPLE_MESH
  }

  private static final Need[] NEEDS = Need.values();
  private static final ValueLayout INT = ValueLayout.JAVA_INT;
  private static final ValueLayout FLOAT = ValueLayout.JAVA_FLOAT;
  private static final ValueLayout ADDR = ValueLayout.ADDRESS;
  private static final MethodHandle TEXTURE =
      NativeLibrary.link(
          "thorium_land_texture", FunctionDescriptor.of(INT, INT, INT, FLOAT, FLOAT));
  private static final MethodHandle BEGIN =
      NativeLibrary.link("thorium_build_begin", FunctionDescriptor.ofVoid());
  private static final MethodHandle REUSE =
      NativeLibrary.linkHeap("thorium_build_reuse", FunctionDescriptor.of(INT, INT, ADDR, ADDR));
  private static final MethodHandle EMPTY =
      NativeLibrary.linkHeap("thorium_build_empty", FunctionDescriptor.ofVoid(INT, ADDR));
  private static final MethodHandle RUN =
      NativeLibrary.linkHeap(
          "thorium_build_run",
          FunctionDescriptor.ofVoid(
              INT, ADDR, ADDR, ADDR, ADDR, ADDR, ADDR, ADDR, ADDR, ADDR, ADDR, ADDR));
  private static final MethodHandle FAIL =
      NativeLibrary.link("thorium_build_fail", FunctionDescriptor.ofVoid(INT));

  private Builds() {}

  /**
   * A texture got a number; {@code repeats} if it stands still and has the usual size. Returns
   * whether whole block faces can be drawn with a repeating copy of it.
   */
  public static boolean texture(int number, boolean repeats, float u, float v) {
    return NativeLibrary.call(() -> (int) TEXTURE.invokeExact(number, repeats ? 1 : 0, u, v)) != 0;
  }

  /** The calling thread starts on a section. */
  public static void begin() {
    NativeLibrary.run(() -> {
      BEGIN.invokeExact();
    });
  }

  /** Finishes a job with a mesh made before from the same blocks, if there is one. */
  public static Need reuse(int job, int[] ids, byte[] light) {
    int need =
        NativeLibrary.call(() ->
            (int) REUSE.invokeExact(job, MemorySegment.ofArray(ids), MemorySegment.ofArray(light)));
    return NEEDS[need];
  }

  /** Finishes a job with nothing to draw; {@code free} has a bit for each open block. */
  public static void empty(int job, int[] free) {
    NativeLibrary.run(() -> {
      EMPTY.invokeExact(job, MemorySegment.ofArray(free));
    });
  }

  /** Finishes a job by building its mesh. */
  public static void run(int job, int[] free, MeshInput in) {
    int[] counts = {in.animatedCount(), in.cellCount(), in.quadCount(), in.fluidCount()};
    NativeLibrary.run(() -> {
      RUN.invokeExact(
          job,
          MemorySegment.ofArray(free),
          MemorySegment.ofArray(in.animated()),
          MemorySegment.ofArray(counts),
          MemorySegment.ofArray(in.cells()),
          MemorySegment.ofArray(in.quads()),
          MemorySegment.ofArray(in.fluids()),
          MemorySegment.ofArray(in.flags()),
          MemorySegment.ofArray(in.light()),
          in.shades(),
          MemorySegment.ofArray(in.fluidGroup()),
          MemorySegment.ofArray(in.fluidHeight()));
    });
  }

  /** A section could not be read: it shows nothing. */
  public static void fail(int job) {
    NativeLibrary.run(() -> {
      FAIL.invokeExact(job);
    });
  }
}
