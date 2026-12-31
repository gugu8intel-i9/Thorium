package dev.thorium.mesh;

public final class MeshBounds {
   public static final int[] NO_FACES = new int[0];

   /** Per direction: the axis (0 x, 1 y, 2 z) it faces along, and those its two sides run along. */
   private static final int[] AXIS = {1, 1, 2, 2, 0, 0}, U_AXIS = {0, 2, 1, 0, 2, 1}, V_AXIS = {2, 0, 0, 1, 1, 2};

   /**
    * The solid grid faces merged again by shape alone (texture and light do not matter for what they hide), in the
    * layout of a grid quad's first word.
    */
   private static final ThreadLocal<int[]> ROWS = ThreadLocal.withInitial(() -> new int[6 * 16 * 16]);

   static int[] occluders(int[] grid) {
      if (grid.length == 0) {
         return NO_FACES;
      }

      int[] rows = ROWS.get(); // direction, layer, v: a bit per block along u; the loop below leaves it all 0 again
      for (int i = 0; i < grid.length; i += ThoriumMesh.GRID_INTS) {
         int q = grid[i];
         int dir = q >> 12 & 7;
         if ((q >> 27 & 1) == 0 && dir < 6) {
            int run = (2 << (q >> 15 & 15)) - 1 << (q >> U_AXIS[dir] * 4 & 15);
            int row = (dir << 4 | q >> AXIS[dir] * 4 & 15) << 4 | q >> V_AXIS[dir] * 4 & 15;
            for (int v = 0; v <= (q >> 19 & 15); v++) {
               rows[row + v] |= run;
            }
         }
      }

      int[] out = new int[64];
      int n = 0;
      for (int row = 0; row < rows.length; row++) {
         while (rows[row] != 0) {
            int u = Integer.numberOfTrailingZeros(rows[row]);
            int width = Integer.numberOfTrailingZeros(~(rows[row] >> u));
            int run = (1 << width) - 1 << u;
            int height = 0;
            do {
               rows[row + height++] &= ~run;
            } while ((row & 15) + height < 16 && (rows[row + height] & run) == run);

            int dir = row >> 8;
            if (n == out.length) {
               out = java.util.Arrays.copyOf(out, n * 2);
            }

            out[n++] = (row >> 4 & 15) << AXIS[dir] * 4 | u << U_AXIS[dir] * 4 | (row & 15) << V_AXIS[dir] * 4
               | dir << 12 | width - 1 << 15 | height - 1 << 19;
         }
      }

      return java.util.Arrays.copyOf(out, n);
   }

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
      mesh.occluders = occluders(mesh.grid[ThoriumMesh.SOLID]);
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
