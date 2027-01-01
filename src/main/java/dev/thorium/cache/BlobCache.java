package dev.thorium.cache;

import dev.thorium.Thorium;
import dev.thorium.nativebridge.NativeCore;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.CRC32;
import java.util.zip.CRC32C;
import org.jspecify.annotations.Nullable;

/** Keeps results that take long to work out on disk, packed. */
public final class BlobCache {
  private static final ExecutorService WRITER =
      Executors.newSingleThreadExecutor(
          Thread.ofPlatform().daemon().name("Thorium cache writer").factory());
  private final Path dir;
  private final Path pack;

  /**
   * Added since the game started; joined to the pack at the next start, because the pack is in use.
   */
  private final Path fresh;

  @Nullable private PackFile file;
  private final Set<String> pending = ConcurrentHashMap.newKeySet();

  BlobCache(Path dir) {
    this.dir = dir;
    this.pack = dir.resolve("cache.pack");
    this.fresh = dir.resolve("cache.pack.new");
  }

  /** Names an entry after what it was made from. */
  public static String key(byte[] source, int length, int variant) {
    CRC32C a = new CRC32C();
    a.update(source, 0, length);
    CRC32 b = new CRC32();
    b.update(source, 0, length);
    return String.format("%08x%08x%x-%d", a.getValue(), b.getValue(), length, variant);
  }

  private synchronized PackFile file() {
    if (this.file == null) {
      this.file = this.open();
    }
    return this.file;
  }

  private PackFile open() {
    if (Files.isRegularFile(this.pack)) {
      try {
        return PackFile.open(this.pack);
      } catch (IOException e) {
        Thorium.LOGGER.warn("Thorium cache {} unreadable, starting fresh", this.pack, e);
      }
    }
    return PackFile.empty();
  }

  /** An entry, or null if it isn't there or can't be read. */
  public BlobCache.@Nullable Entry get(String key) {
    NativeCore core = NativeCore.get();
    if (core == null) {
      return null;
    }
    PackFile.Item item = this.file().read(key);
    if (item == null) {
      return null;
    }
    byte[] raw = new byte[item.rawLength()];
    if (core.lz4Decompress(item.packed(), item.packed().length, raw) != raw.length) {
      return null;
    }
    return new BlobCache.Entry(item.meta(), raw);
  }

  /** Packs and writes an entry in the background, unless it is there already. */
  public void put(String key, int[] meta, ByteBuffer data) {
    NativeCore core = NativeCore.get();
    if (core == null || this.file().contains(key) || !this.pending.add(key)) {
      return;
    }
    byte[] raw = new byte[data.remaining()];
    data.duplicate().get(raw);
    WRITER.execute(() -> {
      core.backgroundThread();
      byte[] packed = core.lz4Compress(raw, raw.length);
      if (packed.length > 0) {
        this.append(key, new PackFile.Item(meta, raw.length, packed));
      }
    });
  }

  private void append(String key, PackFile.Item item) {
    try {
      Files.createDirectories(this.dir);
      Files.write(
          this.fresh, item.write(key), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    } catch (IOException e) {
      Thorium.LOGGER.debug("Thorium cache write failed for {}", key, e);
    }
  }

  void mergePending() {
    if (Files.isRegularFile(this.fresh)) {
      try {
        try (OutputStream out =
            Files.newOutputStream(
                this.pack, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
          Files.copy(this.fresh, out);
        }

        Files.delete(this.fresh);
      } catch (IOException e) {
        Thorium.LOGGER.warn("Thorium cache merge failed", e);
      }
    }
  }

  /** Something kept: a few numbers and the data itself. */
  public static final class Entry {
    private final int[] meta;
    private final byte[] data;

    Entry(int[] meta, byte[] data) {
      this.meta = meta;
      this.data = data;
    }

    /** One of the few numbers. */
    public int number(int at) {
      return this.meta[at];
    }

    /** The data, unpacked. */
    public ByteBuffer data() {
      return ByteBuffer.wrap(this.data).asReadOnlyBuffer();
    }
  }
}
