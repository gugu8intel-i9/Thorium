package dev.thorium.nativebridge;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.mesh.MeshInput;
import java.lang.foreign.MemorySegment;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/** The Rust core, when it loads and works; everything it does has a Java version too. */
public final class NativeCore {
  private static final int ABI_VERSION = 11;
  @Nullable private static NativeCore instance;
  private static boolean tried;
  private final NativeCulling culling = new NativeCulling();

  private NativeCore() {}

  @Nullable
  public static NativeCore get() {
    if (!tried) {
      tried = true;
      instance = load();
    }
    return instance;
  }

  @Nullable
  private static NativeCore load() {
    if (!ThoriumConfig.get().nativeCore) {
      Thorium.LOGGER.info("Thorium native core off, using Java code");
      return null;
    }
    try {
      int version = (int) CoreFunctions.ABI_VERSION.invokeExact();
      if (version != ABI_VERSION) {
        throw new IllegalStateException("native core ABI " + version + ", expected " + ABI_VERSION);
      }
      NativeCore core = new NativeCore();
      String problem = NativeSelfTest.run(core);
      if (problem != null) {
        Thorium.LOGGER.warn(
            "Thorium native core gave different results than Java ({}), using Java code", problem);
        return null;
      }
      Thorium.LOGGER.info("Thorium native core loaded ({})", NativeLibrary.platform());
      return core;
    } catch (Throwable e) {
      Thorium.LOGGER.warn("Thorium native core could not be loaded, using Java code", e);
      return null;
    }
  }

  public NativeCulling culling() {
    return this.culling;
  }

  /**
   * Asks the system to run the calling thread behind the game's own threads (Java's thread
   * priorities do nothing on macOS and Linux).
   */
  public void backgroundThread() {
    try {
      CoreFunctions.BACKGROUND_THREAD.invokeExact();
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public long visgraph(int[] free) {
    try {
      return (long) CoreFunctions.VISGRAPH.invokeExact(MemorySegment.ofArray(free));
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public int greedyMerge(long[] keys, int[] out) {
    try {
      return (int)
          CoreFunctions.GREEDY_MERGE.invokeExact(
              MemorySegment.ofArray(keys), MemorySegment.ofArray(out));
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void setMergeFaces(boolean merge) {
    try {
      CoreFunctions.SET_MERGE_FACES.invokeExact((merge ? 1 : 0));
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void radixSortDescending(float[] keys, int n, int[] out) {
    try {
      CoreFunctions.RADIX_SORT.invokeExact(
          MemorySegment.ofArray(keys), n, MemorySegment.ofArray(out));
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  /** Returns how much of {@code out} it filled, or less than 0 if it can't do this section. */
  public int meshBlocks(MeshInput in, int[] out, boolean lod) {
    try {
      return (int)
          CoreFunctions.MESH_BLOCKS.invokeExact(
              MemorySegment.ofArray(in.cells()),
              in.cellCount(),
              MemorySegment.ofArray(in.quads()),
              in.quadCount(),
              MemorySegment.ofArray(in.flags()),
              MemorySegment.ofArray(in.light()),
              MemorySegment.ofArray(in.shade()),
              MemorySegment.ofArray(in.fluids()),
              in.fluidCount(),
              MemorySegment.ofArray(in.fluidGroup()),
              MemorySegment.ofArray(in.fluidHeight()),
              MemorySegment.ofArray(out),
              out.length,
              (lod ? 1 : 0));
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public byte @Nullable [] lz4Compress(byte[] data, int length) {
    try {
      int bound = (int) CoreFunctions.LZ4_BOUND.invokeExact(length);
      byte[] out = new byte[bound];
      int n =
          (int)
              CoreFunctions.LZ4_COMPRESS.invokeExact(
                  MemorySegment.ofArray(data), length, MemorySegment.ofArray(out), bound);
      return n < 0 ? null : Arrays.copyOf(out, n);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public int lz4Decompress(byte[] packed, int length, byte[] out) {
    try {
      return (int)
          CoreFunctions.LZ4_DECOMPRESS.invokeExact(
              MemorySegment.ofArray(packed), length, MemorySegment.ofArray(out), out.length);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }
}
