package dev.thorium.mesh;

import java.util.Arrays;

final class IntBuilder {
   int[] data = new int[1024];
   int size;

   void add(int value) {
      if (this.size == this.data.length) {
         this.data = Arrays.copyOf(this.data, this.size * 2);
      }

      this.data[this.size++] = value;
   }

   void addAll(int[] values, int from, int count) {
      if (this.size + count > this.data.length) {
         this.data = Arrays.copyOf(this.data, Math.max(this.size + count, this.data.length * 2));
      }

      System.arraycopy(values, from, this.data, this.size, count);
      this.size += count;
   }

   void clear() {
      this.size = 0;
   }

   int[] toArray() {
      return Arrays.copyOf(this.data, this.size);
   }
}
