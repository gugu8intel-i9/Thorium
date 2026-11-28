package dev.thorium.mesh;

import java.util.Arrays;

final class FloatBuilder {
   float[] data = new float[256];
   int size;

   void add(float value) {
      if (this.size == this.data.length) {
         this.data = Arrays.copyOf(this.data, this.size * 2);
      }

      this.data[this.size++] = value;
   }

   void clear() {
      this.size = 0;
   }

   float[] toArray() {
      return Arrays.copyOf(this.data, this.size);
   }
}
