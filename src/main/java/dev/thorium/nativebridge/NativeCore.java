package dev.thorium.nativebridge;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.mesh.MeshInput;
import java.lang.foreign.MemorySegment;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/** The Rust core, when it loads and works; everything it does has a Java version too. */
public final class NativeCore {
  private static final int ABI_VERSION = 13;
  private final NativeCulling culling = new NativeCulling();

  private NativeCore() {}

  /** The core, or null where it can't run. */
  @Nullable
  public static NativeCore get() {
    return Loaded.CORE;
  }

  /** Loads the core for whichever thread asks first. */
  private static final class Loaded {
    @Nullable static final NativeCore CORE = load();
  }

  @Nullable
  private static NativeCore load() {
    if (!ThoriumConfig.get().nativeCore) {
      Thorium.LOGGER.info("Thorium native core off, using Java code");
      return null;
    }
    try {
      int version = NativeLibrary.call(() -> (int) CoreFunctions.ABI_VERSION.invokeExact());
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
      Thorium.LOGGER.info("Thorium native core loaded ({})", NativeLibrary.PLATFORM);
      return core;
    } catch (IllegalStateException | LinkageError e) {
      Thorium.LOGGER.warn("Thorium native core could not be loaded, using Java code", e);
      return null;
    }
  }

  /** Its search for what is hidden. */
  public NativeCulling culling() {
    return this.culling;
  }

  /**
   * Asks the system to run the calling thread behind the game's own threads (Java's thread
   * priorities do nothing on macOS and Linux).
   */
  public void backgroundThread() {
    NativeLibrary.run(() -> {
      CoreFunctions.BACKGROUND_THREAD.invokeExact();
    });
  }

  /**
   * Puts the threads that load and build the world, and Java's compiler, behind those that draw.
   * Returns how many there are.
   */
  public int calmThreads() {
    return NativeLibrary.call(() -> (int) CoreFunctions.CALM_THREADS.invokeExact());
  }

  /** Which sides of a section can see each other; {@code free} has a bit for each open block. */
  public long visgraph(int[] free) {
    return NativeLibrary.call(
        () -> (long) CoreFunctions.VISGRAPH.invokeExact(MemorySegment.ofArray(free)));
  }

  /** Joins faces; returns how many are left in {@code out}. */
  public int greedyMerge(long[] keys, int[] out) {
    return NativeLibrary.call(() ->
        (int)
            CoreFunctions.GREEDY_MERGE.invokeExact(
                MemorySegment.ofArray(keys), MemorySegment.ofArray(out)));
  }

  /** Whether the joining does anything. */
  public void mergeFaces(boolean merge) {
    NativeLibrary.run(() -> {
      CoreFunctions.SET_MERGE_FACES.invokeExact(merge ? 1 : 0);
    });
  }

  /** Writes the order of the first {@code n} keys, biggest first. */
  public void radixSortDescending(float[] keys, int n, int[] out) {
    NativeLibrary.run(() -> {
      CoreFunctions.RADIX_SORT.invokeExact(
          MemorySegment.ofArray(keys), n, MemorySegment.ofArray(out));
    });
  }

  /** Returns how much of {@code out} it filled, or less than 0 if it can't do this section. */
  public int meshBlocks(MeshInput in, int[] out, boolean lod) {
    return NativeLibrary.call(() ->
        (int)
            CoreFunctions.MESH_BLOCKS.invokeExact(
                MemorySegment.ofArray(in.cells()),
                in.cellCount(),
                MemorySegment.ofArray(in.quads()),
                in.quadCount(),
                MemorySegment.ofArray(in.flags()),
                MemorySegment.ofArray(in.light()),
                in.shades(),
                MemorySegment.ofArray(in.fluids()),
                in.fluidCount(),
                MemorySegment.ofArray(in.fluidGroup()),
                MemorySegment.ofArray(in.fluidHeight()),
                MemorySegment.ofArray(out),
                out.length,
                lod ? 1 : 0));
  }

  /** Packs the first {@code length} bytes; the result is empty if that isn't possible. */
  public byte[] lz4Compress(byte[] data, int length) {
    int bound = NativeLibrary.call(() -> (int) CoreFunctions.LZ4_BOUND.invokeExact(length));
    byte[] out = new byte[bound];
    int packed =
        NativeLibrary.call(() ->
            (int)
                CoreFunctions.LZ4_COMPRESS.invokeExact(
                    MemorySegment.ofArray(data), length, MemorySegment.ofArray(out), bound));
    return Arrays.copyOf(out, Math.max(0, packed));
  }

  /** Returns how many bytes came out, or less than 0 if the data is damaged. */
  public int lz4Decompress(byte[] packed, int length, byte[] out) {
    return NativeLibrary.call(() ->
        (int)
            CoreFunctions.LZ4_DECOMPRESS.invokeExact(
                MemorySegment.ofArray(packed), length, MemorySegment.ofArray(out), out.length));
  }
}
