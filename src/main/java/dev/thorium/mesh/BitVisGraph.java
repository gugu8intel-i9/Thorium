package dev.thorium.mesh;

import dev.thorium.nativebridge.NativeCore;
import java.util.Arrays;

public final class BitVisGraph {
   public static final long ALL_CONNECTED = 68719476735L;
   private static final int N = 16;
   private static final int MASK = 65535;

   private BitVisGraph() {
   }

   private static int row(int y, int z) {
      return y * 16 + z;
   }

   public static long compute(int[] free) {
      NativeCore core = NativeCore.get();
      return core != null ? core.visgraph(free) : computeJava(free);
   }

   public static long computeJava(int[] free) {
      int[] visited = new int[256];
      int[] region = new int[256];
      long result = 0L;

      for (int y = 0; y < 16; y++) {
         for (int z = 0; z < 16; z++) {
            int r = row(y, z);
            boolean borderRow = y == 0 || y == 15 || z == 0 || z == 15;

            for (int candidates = free[r] & ~visited[r] & (borderRow ? '\uffff' : '老'); candidates != 0; candidates &= ~visited[r]) {
               int bit = Integer.lowestOneBit(candidates);
               Arrays.fill(region, 0);
               region[r] = bit;
               fill(free, region);
               int faces = touchedFaces(region);
               result |= connectAll(faces);

               for (int i = 0; i < 256; i++) {
                  visited[i] |= region[i];
               }
            }
         }
      }

      return result;
   }

   private static void fill(int[] free, int[] region) {
      boolean changed = true;

      while (changed) {
         changed = false;

         for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < 256; k++) {
               int i = pass == 0 ? k : 255 - k;
               int y = i / 16;
               int z = i % 16;
               int cur = region[i];
               int grow = cur | cur << 1 | cur >>> 1;
               if (y > 0) {
                  grow |= region[i - 16];
               }

               if (y < 15) {
                  grow |= region[i + 16];
               }

               if (z > 0) {
                  grow |= region[i - 1];
               }

               if (z < 15) {
                  grow |= region[i + 1];
               }

               grow &= free[i] & 65535;
               int spread = grow;

               int prev;
               do {
                  prev = spread;
                  spread = (spread | spread << 1 | spread >>> 1) & free[i] & 65535;
               } while (spread != prev);

               if (spread != cur) {
                  region[i] = spread;
                  changed = true;
               }
            }
         }
      }
   }

   private static int touchedFaces(int[] region) {
      int faces = 0;

      for (int y = 0; y < 16; y++) {
         for (int z = 0; z < 16; z++) {
            int bits = region[row(y, z)];
            if (bits != 0) {
               if (y == 0) {
                  faces |= 1;
               }

               if (y == 15) {
                  faces |= 2;
               }

               if (z == 0) {
                  faces |= 4;
               }

               if (z == 15) {
                  faces |= 8;
               }

               if ((bits & 1) != 0) {
                  faces |= 16;
               }

               if ((bits & 32768) != 0) {
                  faces |= 32;
               }
            }
         }
      }

      return faces;
   }

   private static long connectAll(int faces) {
      long bits = 0L;

      for (int a = 0; a < 6; a++) {
         if ((faces & 1 << a) != 0) {
            for (int b = 0; b < 6; b++) {
               if ((faces & 1 << b) != 0) {
                  bits |= 1L << a * 6 + b;
               }
            }
         }
      }

      return bits;
   }

   public static boolean connected(long graph, int a, int b) {
      return (graph >>> a * 6 + b & 1L) != 0L;
   }
}
