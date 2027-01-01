package dev.thorium.mesh;

public final class Dir {
   public static final int DOWN = 0;
   public static final int UP = 1;
   public static final int NORTH = 2;
   public static final int SOUTH = 3;
   public static final int WEST = 4;
   public static final int EAST = 5;
   public static final int[] DX = new int[]{0, 0, 0, 0, -1, 1};
   public static final int[] DY = new int[]{-1, 1, 0, 0, 0, 0};
   public static final int[] DZ = new int[]{0, 0, -1, 1, 0, 0};
   public static final int[] OPPOSITE = new int[]{1, 0, 3, 2, 5, 4};
   public static final int[][] U = new int[][]{{1, 0, 0}, {0, 0, 1}, {0, 1, 0}, {1, 0, 0}, {0, 0, 1}, {0, 1, 0}};
   public static final int[][] V = new int[][]{{0, 0, 1}, {1, 0, 0}, {1, 0, 0}, {0, 1, 0}, {0, 1, 0}, {0, 0, 1}};

   public static int axis(int dir) {
      return dir < 2 ? 1 : (dir < 4 ? 2 : 0);
   }

   public static boolean positive(int dir) {
      return (dir & 1) == 1;
   }

   /** The axis, 0 to 2, that one of the directions in {@link #U} and {@link #V} runs along. */
   static int along(int[] direction) {
      return direction[0] != 0 ? 0 : direction[1] != 0 ? 1 : 2;
   }

   private Dir() {
   }
}
