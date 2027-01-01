package dev.thorium.mesh;

public final class Grid {
   public static final int SIZE = 18;
   public static final int VOLUME = 5832;
   public static final int ROWS = 324;

   private Grid() {
   }

   public static int index(int x, int y, int z) {
      return row(y, z) * SIZE + x;
   }

   public static int row(int y, int z) {
      return y * SIZE + z;
   }

   static boolean contains(int x, int y, int z) {
      return Math.min(x, Math.min(y, z)) >= 0 && Math.max(x, Math.max(y, z)) < SIZE;
   }
}
