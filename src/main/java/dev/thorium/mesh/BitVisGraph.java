package dev.thorium.mesh;

import dev.thorium.nativebridge.NativeCore;
import java.util.Arrays;

/** Works out which sides of a section can see each other through its open blocks. */
public final class BitVisGraph {
   static final int SIZE = 16;
   static final int ROWS = SIZE * SIZE;
   public static final long ALL_CONNECTED = 0xFFFFFFFFFL;
   private static final int LAST = SIZE - 1;
   private static final int SIDES = 6;
   private static final int FULL_ROW = 0xFFFF;
   private static final int ROW_ENDS = 0x8001;

   private BitVisGraph() {
   }

   private static int row(int y, int z) {
      return y * SIZE + z;
   }

   public static long compute(int[] free) {
      NativeCore core = NativeCore.get();
      return core != null ? core.visgraph(free) : computeJava(free);
   }

   /** Fills every open space that touches the section's edge, one after the other, and notes which sides each reaches. */
   public static long computeJava(int[] free) {
      int[] visited = new int[ROWS];
      int[] region = new int[ROWS];
      long result = 0L;
      for (int r = 0; r < ROWS; r++) {
         int edge = isEdge(r / SIZE) || isEdge(r % SIZE) ? FULL_ROW : ROW_ENDS;
         for (int left = free[r] & edge & ~visited[r]; left != 0; left &= ~visited[r]) {
            Arrays.fill(region, 0);
            region[r] = Integer.lowestOneBit(left);
            fill(free, region);
            result |= connectAll(touchedSides(region));
            for (int i = 0; i < ROWS; i++) {
               visited[i] |= region[i];
            }
         }
      }
      return result;
   }

   private static boolean isEdge(int position) {
      return position == 0 || position == LAST;
   }

   private static void fill(int[] free, int[] region) {
      boolean changed = true;
      while (changed) {
         changed = false;
         for (int i = 0; i < ROWS; i++) {
            changed |= grow(free, region, i);
         }
         for (int i = ROWS - 1; i >= 0; i--) {
            changed |= grow(free, region, i);
         }
      }
   }

   /** Lets a row take in the open blocks next to what its neighbours and it already hold. */
   private static boolean grow(int[] free, int[] region, int i) {
      int y = i / SIZE;
      int z = i % SIZE;
      int open = free[i] & FULL_ROW;
      int spread = region[i];
      spread |= y > 0 ? region[i - SIZE] : 0;
      spread |= y < LAST ? region[i + SIZE] : 0;
      spread |= z > 0 ? region[i - 1] : 0;
      spread |= z < LAST ? region[i + 1] : 0;
      spread &= open;
      int before;
      do {
         before = spread;
         spread = (spread | spread << 1 | spread >>> 1) & open;
      } while (spread != before);
      boolean grown = spread != region[i];
      region[i] = spread;
      return grown;
   }

   private static int touchedSides(int[] region) {
      int sides = 0;
      for (int i = 0; i < ROWS; i++) {
         if (region[i] != 0) {
            sides |= touched(i / SIZE, Dir.DOWN) | touched(i % SIZE, Dir.NORTH);
            sides |= (region[i] & 1) << Dir.WEST;
            sides |= (region[i] >>> LAST & 1) << Dir.EAST;
         }
      }
      return sides;
   }

   private static int touched(int position, int lowSide) {
      if (position == 0) {
         return 1 << lowSide;
      }
      return position == LAST ? 2 << lowSide : 0;
   }

   private static long connectAll(int sides) {
      long bits = 0L;
      for (int a = 0; a < SIDES; a++) {
         if ((sides & 1 << a) != 0) {
            bits |= (long)sides << a * SIDES;
         }
      }
      return bits;
   }

   public static boolean connected(long graph, int a, int b) {
      return (graph >>> a * SIDES + b & 1L) != 0L;
   }
}
