package dev.thorium.mesh;

public final class Grid {
   public static final int SIZE = 18;
   public static final int VOLUME = 5832;
   public static final int ROWS = 324;

   private Grid() {
   }

   public static int index(int x, int y, int z) {
      return (y * 18 + z) * 18 + x;
   }

   public static int row(int y, int z) {
      return y * 18 + z;
   }
}
