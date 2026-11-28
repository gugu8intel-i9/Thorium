package dev.thorium.mesh;

import dev.thorium.nativebridge.NativeCore;
import java.util.Arrays;

public final class RadixSort {
   private RadixSort() {
   }

   public static int[] sortDescending(float[] keys, int n) {
      NativeCore core = NativeCore.get();
      if (core != null && n > 0) {
         int[] out = new int[n];
         core.radixSortDescending(keys, n, out);
         return out;
      } else {
         return sortDescendingJava(keys, n);
      }
   }

   public static int[] sortDescendingJava(float[] keys, int n) {
      int[] index = new int[n];
      int[] temp = new int[n];
      int[] bits = new int[n];

      for (int i = 0; i < n; i++) {
         index[i] = i;
         bits[i] = ~Float.floatToRawIntBits(Math.max(keys[i], 0.0F));
      }

      int[] count = new int[256];

      for (int shift = 0; shift < 32; shift += 8) {
         Arrays.fill(count, 0);

         for (int i = 0; i < n; i++) {
            count[bits[index[i]] >>> shift & 0xFF]++;
         }

         int sum = 0;

         for (int b = 0; b < 256; b++) {
            int c = count[b];
            count[b] = sum;
            sum += c;
         }

         for (int i = 0; i < n; i++) {
            int idx = index[i];
            temp[count[bits[idx] >>> shift & 0xFF]++] = idx;
         }

         int[] swap = index;
         index = temp;
         temp = swap;
      }

      return index;
   }
}
