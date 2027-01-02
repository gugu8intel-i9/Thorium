package dev.thorium.nativebridge;

import dev.thorium.Thorium;
import java.lang.foreign.MemorySegment;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/** The Rust core, where it loads; without it Minecraft draws the land itself. */
public final class NativeCore {
  private static final int ABI_VERSION = 14;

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
    try {
      int version = NativeLibrary.call(() -> (int) CoreFunctions.ABI_VERSION.invokeExact());
      if (version != ABI_VERSION) {
        throw new IllegalStateException("native core ABI " + version + ", expected " + ABI_VERSION);
      }
      Thorium.LOGGER.info("Thorium native core loaded ({})", NativeLibrary.PLATFORM);
      return new NativeCore();
    } catch (IllegalStateException | LinkageError e) {
      Thorium.LOGGER.warn("Thorium native core could not be loaded", e);
      return null;
    }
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

  /** Whether equal faces next to each other are joined into one. */
  public void mergeFaces(boolean merge) {
    NativeLibrary.run(() -> {
      CoreFunctions.SET_MERGE_FACES.invokeExact(merge ? 1 : 0);
    });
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
