package dev.thorium.mesh;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

public final class MaterialRegistry {
   public static final int MAX_MATERIALS = 16777216;
   private final Long2IntOpenHashMap ids = new Long2IntOpenHashMap();
   private final IntArrayList entries = new IntArrayList();
   private volatile int count;

   public MaterialRegistry() {
      this.ids.defaultReturnValue(-1);
   }

   public static long key(int spriteId, int rgb) {
      return (long)spriteId << 24 | rgb & 16777215;
   }

   public synchronized int id(long key) {
      int id = this.ids.get(key);
      if (id < 0 && this.count < 16777216) {
         id = this.count;
         this.ids.put(key, id);
         this.entries.add((int)(key >>> 24));
         this.entries.add((int)(key & 16777215L));
         this.count = id + 1;
      }

      return id;
   }

   public int count() {
      return this.count;
   }

   public synchronized int[] entries(int from, int to) {
      int[] out = new int[(to - from) * 2];
      this.entries.getElements(from * 2, out, 0, out.length);
      return out;
   }
}
