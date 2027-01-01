package dev.thorium.mesh;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** Keeps finished meshes in memory, so that a place seen before needs no building. */
public final class MeshCache {
  private static final int FIRST_ENTRIES = 4096;
  private static final float LOAD_FACTOR = 0.75F;
  private static final long LARGEST_SHARE = 4L;
  private static final long HASH_START = -7046029254386353131L;
  private static final long HASH_FACTOR = -4658895280553007687L;
  private static final int HASH_SHIFT = 31;
  private static final int LIGHT_SHIFT = 32;
  private final Map<Long, Entry> entries = new LinkedHashMap<>(FIRST_ENTRIES, LOAD_FACTOR, true);
  private final long budgetBytes;
  private long usedBytes;
  private long hits;
  private long misses;

  private record Entry(long hash, PackedMesh mesh) {}

  /** Keeps at most this many bytes. */
  public MeshCache(long budgetBytes) {
    this.budgetBytes = budgetBytes;
  }

  /** How many bytes are in use. */
  public synchronized long usedBytes() {
    return this.usedBytes;
  }

  /** How often a finished mesh could be used again. */
  public synchronized long hits() {
    return this.hits;
  }

  /** How often there was none to use again. */
  public synchronized long misses() {
    return this.misses;
  }

  /** Sums up what a mesh is made from. */
  static long hash(int[] ids, byte[] light) {
    long hash = HASH_START;
    for (int i = 0; i < ids.length; i++) {
      hash = (hash ^ (ids[i] | Byte.toUnsignedLong(light[i]) << LIGHT_SHIFT)) * HASH_FACTOR;
      hash ^= hash >>> HASH_SHIFT;
    }
    return hash;
  }

  /** Returns the mesh kept for this place if it was made from the same blocks. */
  synchronized @Nullable ThoriumMesh get(long key, long hash) {
    Entry entry = this.entries.get(key);
    if (entry == null || entry.hash != hash) {
      this.misses++;
      return null;
    }
    this.hits++;
    return entry.mesh.unpack();
  }

  void put(long key, long hash, ThoriumMesh mesh) {
    PackedMesh packed = new PackedMesh(mesh);
    if (packed.bytes() > this.budgetBytes / LARGEST_SHARE) {
      packed.free();
      return;
    }
    synchronized (this) {
      this.forget(this.entries.put(key, new Entry(hash, packed)));
      this.usedBytes += packed.bytes();
      Iterator<Entry> oldest = this.entries.values().iterator();
      while (this.usedBytes > this.budgetBytes && oldest.hasNext()) {
        Entry entry = oldest.next();
        oldest.remove();
        this.forget(entry);
      }
    }
  }

  private void forget(@Nullable Entry entry) {
    if (entry != null) {
      this.usedBytes -= entry.mesh.bytes();
      entry.mesh.free();
    }
  }

  /** Drops every mesh. */
  public synchronized void clear() {
    this.entries.values().forEach(this::forget);
    this.entries.clear();
  }
}
