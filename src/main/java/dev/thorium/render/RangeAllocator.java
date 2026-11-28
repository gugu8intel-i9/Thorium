package dev.thorium.render;

import java.util.Comparator;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Map.Entry;

public final class RangeAllocator {
   private final TreeMap<Long, Long> byOffset = new TreeMap<>();
   private final TreeSet<RangeAllocator.Block> bySize = new TreeSet<>(
      Comparator.comparingLong(RangeAllocator.Block::size).thenComparingLong(RangeAllocator.Block::offset)
   );
   private long capacity;
   private long used;

   public RangeAllocator(long capacity) {
      this.capacity = capacity;
      this.addFree(0L, capacity);
   }

   public long capacity() {
      return this.capacity;
   }

   public long used() {
      return this.used;
   }

   public long allocate(long size) {
      if (size <= 0L) {
         throw new IllegalArgumentException("size " + size);
      } else {
         RangeAllocator.Block fit = this.bySize.ceiling(new RangeAllocator.Block(-1L, size));
         if (fit == null) {
            return -1L;
         } else {
            this.removeFree(fit.offset, fit.size);
            if (fit.size > size) {
               this.addFree(fit.offset + size, fit.size - size);
            }

            this.used += size;
            return fit.offset;
         }
      }
   }

   public void free(long offset, long size) {
      this.used -= size;
      long start = offset;
      long end = offset + size;
      Entry<Long, Long> before = this.byOffset.floorEntry(offset);
      if (before != null && before.getKey() + before.getValue() == offset) {
         this.removeFree(before.getKey(), before.getValue());
         start = before.getKey();
      }

      Long afterSize = this.byOffset.get(end);
      if (afterSize != null) {
         this.removeFree(end, afterSize);
         end += afterSize;
      }

      this.addFree(start, end - start);
   }

   public void grow(long newCapacity) {
      long old = this.capacity;
      this.capacity = newCapacity;
      this.used += newCapacity - old;
      this.free(old, newCapacity - old);
   }

   private void addFree(long offset, long size) {
      this.byOffset.put(offset, size);
      this.bySize.add(new RangeAllocator.Block(offset, size));
   }

   private void removeFree(long offset, long size) {
      this.byOffset.remove(offset);
      this.bySize.remove(new RangeAllocator.Block(offset, size));
   }

   private record Block(long offset, long size) {
   }
}
