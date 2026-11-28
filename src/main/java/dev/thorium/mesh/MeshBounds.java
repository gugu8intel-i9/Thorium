package dev.thorium.mesh;

public final class MeshBounds {
   public static final int GROUPS = 48;
   public static final int BOX_BYTES = 288;
   public static final byte[] FULL_BOXES = fullBoxes();
   public static final float[] FULL_UNION = new float[]{0.0F, 0.0F, 0.0F, 16.0F, 16.0F, 16.0F};
   private static final int[] U = new int[]{0, 2, 1, 0, 2, 1};
   private static final int[] V = new int[]{2, 0, 0, 1, 1, 2};
   private static final int[] N = new int[]{1, 1, 2, 2, 0, 0};

   private MeshBounds() {
   }

   private static byte[] fullBoxes() {
      byte[] b = new byte[288];

      for (int g = 0; g < 48; g++) {
         b[g * 6 + 3] = b[g * 6 + 4] = b[g * 6 + 5] = 16;
      }

      return b;
   }

   static int octant(int header) {
      return QuadFormat.headerX(header) >> 3 | QuadFormat.headerY(header) >> 3 << 1 | QuadFormat.headerZ(header) >> 3 << 2;
   }

   static void sortByOctant(int[] src, int ints, int[] dst, int offset, int[] groupCounts, int dir) {
      int quads = ints / 4;
      int[] counts = new int[8];

      for (int q = 0; q < quads; q++) {
         counts[octant(src[q * 4])]++;
      }

      int[] next = new int[8];
      int o = 0;

      for (int at = 0; o < 8; o++) {
         next[o] = at;
         at += counts[o];
         groupCounts[dir * 8 + o] = counts[o];
      }

      for (int q = 0; q < quads; q++) {
         int at = offset + next[octant(src[q * 4])]++ * 4;
         System.arraycopy(src, q * 4, dst, at, 4);
      }
   }

   static void countGroups(int[] grid, int[] dirCounts, int[] groupCounts) {
      int q = 0;

      for (int d = 0; d < 6; d++) {
         for (int i = 0; i < dirCounts[d]; q++) {
            groupCounts[d * 8 + octant(grid[q * 4])]++;
            i++;
         }
      }
   }

   static void compute(ThoriumMesh mesh) {
      byte[] boxes = new byte[288];

      for (int g = 0; g < 48; g++) {
         boxes[g * 6] = boxes[g * 6 + 1] = boxes[g * 6 + 2] = 17;
      }

      float[] all = new float[]{
         Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY
      };
      int[] lo = new int[3];
      int[] hi = new int[3];

      for (int layer = 0; layer < 2; layer++) {
         int[] grid = mesh.grid[layer];
         int q = 0;

         for (int g = 0; g < 48; g++) {
            int dir = g >> 3;

            for (int i = 0; i < mesh.gridGroupCounts[layer][g]; q++) {
               int h = grid[q * 4];
               lo[0] = QuadFormat.headerX(h);
               lo[1] = QuadFormat.headerY(h);
               lo[2] = QuadFormat.headerZ(h);
               if ((dir & 1) == 1) {
                  lo[N[dir]]++;
               }

               hi[0] = lo[0];
               hi[1] = lo[1];
               hi[2] = lo[2];
               hi[U[dir]] = hi[U[dir]] + QuadFormat.headerWidth(h);
               hi[V[dir]] = hi[V[dir]] + QuadFormat.headerHeight(h);

               for (int a = 0; a < 3; a++) {
                  boxes[g * 6 + a] = (byte)Math.min(boxes[g * 6 + a], lo[a]);
                  boxes[g * 6 + 3 + a] = (byte)Math.max(boxes[g * 6 + 3 + a], hi[a]);
                  all[a] = Math.min(all[a], (float)lo[a]);
                  all[3 + a] = Math.max(all[3 + a], (float)hi[a]);
               }

               i++;
            }
         }
      }

      for (int layer = 0; layer < 3; layer++) {
         int[] free = mesh.free[layer];

         for (int v = 0; v + 4 <= free.length; v += 4) {
            float x = QuadFormat.decodePosition(free[v] & 65535);
            float y = QuadFormat.decodePosition(free[v] >>> 16);
            float z = QuadFormat.decodePosition(free[v + 1] & 65535);
            all[0] = Math.min(all[0], x);
            all[1] = Math.min(all[1], y);
            all[2] = Math.min(all[2], z);
            all[3] = Math.max(all[3], x);
            all[4] = Math.max(all[4], y);
            all[5] = Math.max(all[5], z);
         }
      }

      mesh.groupBoxes = boxes;
      mesh.allBox = all;
   }
}
