package dev.thorium.mesh;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Numbers every pair of a texture and a colour that terrain is drawn with. */
public final class MaterialRegistry {
  private static final int MOST_MATERIALS = 1 << 24;
  private static final int RGB_BITS = 24;
  private static final int RGB = (1 << RGB_BITS) - 1;
  private final Long2IntMap ids = new Long2IntOpenHashMap();
  private final IntList entries = new IntArrayList();
  private final AtomicInteger count = new AtomicInteger();

  /** An empty one. */
  public MaterialRegistry() {
    this.ids.defaultReturnValue(-1);
  }

  static long key(int spriteId, int rgb) {
    return (long) spriteId << RGB_BITS | (rgb & RGB);
  }

  synchronized int id(long key) {
    int id = this.ids.get(key);
    if (id < 0 && this.count.get() < MOST_MATERIALS) {
      id = this.count.getAndIncrement();
      this.ids.put(key, id);
      this.entries.add((int) (key >>> RGB_BITS));
      this.entries.add((int) (key & RGB));
    }
    return id;
  }

  /** How many there are so far. */
  public int count() {
    return this.count.get();
  }

  /** Two ints for each material in the range: its texture and its colour. */
  public synchronized int[] entries(int from, int to) {
    int[] out = new int[(to - from) * 2];
    this.entries.getElements(from * 2, out, 0, out.length);
    return out;
  }
}
