package dev.thorium.mesh;

import dev.thorium.nativebridge.NativeCore;
import it.unimi.dsi.fastutil.ints.IntArrayList;

public final class GreedyMerger {
   private final int[] rows = new int[16];
   private final int[] nativeRects = new int[1280];
   private static volatile boolean mergeFaces = true;

   public static void setMergeFaces(boolean merge) {
      mergeFaces = merge;
      NativeCore core = NativeCore.get();
      if (core != null) {
         core.setMergeFaces(merge);
      }
   }

   public static boolean mergeFaces() {
      return mergeFaces;
   }

   public void merge(long[] keys, GreedyMerger.Sink sink) {
      NativeCore core = NativeCore.get();
      if (core == null) {
         this.mergeInJava(keys, sink);
      } else {
         int n = core.greedyMerge(keys, this.nativeRects);

         for (int i = 0; i < n; i++) {
            int o = i * 5;
            sink.quad(this.nativeRects[o], this.nativeRects[o + 1], this.nativeRects[o + 2], this.nativeRects[o + 3], keys[this.nativeRects[o + 4]]);
         }
      }
   }

   public static int[] mergeJava(long[] keys) {
      IntArrayList out = new IntArrayList();
      new GreedyMerger().mergeInJava(keys, (u, v, w, h, key) -> {
         out.add(u);
         out.add(v);
         out.add(w);
         out.add(h);
         out.add(u + v * 16);
      });
      return out.toIntArray();
   }

   private void mergeInJava(long[] keys, GreedyMerger.Sink sink) {
      if (!mergeFaces) {
         for (int cell = 0; cell < 256; cell++) {
            if (keys[cell] != 0L) {
               sink.quad(cell & 15, cell >> 4, 1, 1, keys[cell]);
            }
         }
      } else {
         for (int v = 0; v < 16; v++) {
            int mask = 0;

            for (int u = 0; u < 16; u++) {
               if (keys[u + v * 16] != 0L) {
                  mask |= 1 << u;
               }
            }

            this.rows[v] = mask;
         }

         for (int v = 0; v < 16; v++) {
            while (this.rows[v] != 0) {
               int u0 = Integer.numberOfTrailingZeros(this.rows[v]);
               long key = keys[u0 + v * 16];
               int width = 1;

               while (u0 + width < 16 && (this.rows[v] >>> u0 + width & 1) != 0 && keys[u0 + width + v * 16] == key) {
                  width++;
               }

               int runMask = (width == 32 ? -1 : (1 << width) - 1) << u0;

               int height;
               label85:
               for (height = 1; v + height < 16; height++) {
                  int row = this.rows[v + height];
                  if ((row & runMask) != runMask) {
                     break;
                  }

                  for (int ux = u0; ux < u0 + width; ux++) {
                     if (keys[ux + (v + height) * 16] != key) {
                        break label85;
                     }
                  }
               }

               for (int h = 0; h < height; h++) {
                  this.rows[v + h] = this.rows[v + h] & ~runMask;
               }

               sink.quad(u0, v, width, height, key);
            }
         }
      }
   }

   public interface Sink {
      void quad(int var1, int var2, int var3, int var4, long var5);
   }
}
