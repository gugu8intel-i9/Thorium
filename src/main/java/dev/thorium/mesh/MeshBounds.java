package dev.thorium.mesh;

import java.util.Arrays;

/**
 * Sorts a mesh's faces into groups, by side and by eighth of the section, and measures the box around each group and
 * around the whole mesh, so that parts out of view can be skipped.
 */
public final class MeshBounds {
   public static final int[] NO_FACES = new int[0];
   public static final int GROUPS = 48;
   static final int EIGHTHS = 8;
   private static final int SIDES = 6;
   private static final int AXES = 3;
   private static final int BOX = AXES * 2;
   public static final int BOX_BYTES = GROUPS * BOX;
   private static final int SIZE = 16;
   private static final byte EMPTY_LOW = 17;
   private static final int ROWS = SIDES * SIZE * SIZE;
   public static final byte[] FULL_BOXES = boxes((byte)0, (byte)SIZE);
   public static final float[] FULL_UNION = {0.0F, 0.0F, 0.0F, SIZE, SIZE, SIZE};
   /** For each side, the axis (0 x, 1 y, 2 z) it faces along, and those its width and height run along. */
   private static final int[] AXIS = {1, 1, 2, 2, 0, 0};
   private static final int[] U_AXIS = {0, 2, 1, 0, 2, 1};
   private static final int[] V_AXIS = {2, 0, 0, 1, 1, 2};
   private static final int AXIS_BITS = 4;
   private static final ThreadLocal<int[]> OCCLUDER_ROWS = ThreadLocal.withInitial(() -> new int[ROWS]);

   private MeshBounds() {
   }

   private static byte[] boxes(byte low, byte high) {
      byte[] boxes = new byte[BOX_BYTES];
      for (int i = 0; i < BOX_BYTES; i++) {
         boxes[i] = i % BOX < AXES ? low : high;
      }
      return boxes;
   }

   static void compute(ThoriumMesh mesh) {
      mesh.occluders = occluders(mesh.grid[ThoriumMesh.SOLID]);
      mesh.groupBoxes = boxes(EMPTY_LOW, (byte)0);
      mesh.allBox = new float[BOX];
      Arrays.fill(mesh.allBox, 0, AXES, Float.POSITIVE_INFINITY);
      Arrays.fill(mesh.allBox, AXES, BOX, Float.NEGATIVE_INFINITY);
      for (int layer = 0; layer < mesh.grid.length; layer++) {
         int quad = 0;
         for (int group = 0; group < GROUPS; group++) {
            int end = quad + mesh.gridGroupCounts[layer][group];
            for (; quad < end; quad++) {
               addQuad(mesh, group, mesh.grid[layer][quad * ThoriumMesh.GRID_INTS]);
            }
         }
      }
      for (int[] free : mesh.free) {
         for (int vertex = 0; vertex < free.length; vertex += ThoriumMesh.VERTEX_INTS) {
            grow(mesh.allBox, 0, QuadFormat.decodePosition(free[vertex] & 0xFFFF));
            grow(mesh.allBox, 1, QuadFormat.decodePosition(free[vertex] >>> 16));
            grow(mesh.allBox, 2, QuadFormat.decodePosition(free[vertex + 1] & 0xFFFF));
         }
      }
   }

   private static void addQuad(ThoriumMesh mesh, int group, int header) {
      int dir = group / EIGHTHS;
      for (int axis = 0; axis < AXES; axis++) {
         int low = header >> axis * AXIS_BITS & 15;
         int high = low;
         if (axis == U_AXIS[dir]) {
            high += QuadFormat.headerWidth(header);
         } else if (axis == V_AXIS[dir]) {
            high += QuadFormat.headerHeight(header);
         } else if (Dir.positive(dir)) {
            low++;
            high++;
         }
         int at = group * BOX + axis;
         mesh.groupBoxes[at] = (byte)Math.min(mesh.groupBoxes[at], low);
         mesh.groupBoxes[at + AXES] = (byte)Math.max(mesh.groupBoxes[at + AXES], high);
         grow(mesh.allBox, axis, low);
         grow(mesh.allBox, axis, high);
      }
   }

   private static void grow(float[] box, int axis, float value) {
      box[axis] = Math.min(box[axis], value);
      box[axis + AXES] = Math.max(box[axis + AXES], value);
   }

   private static int eighth(int header) {
      return QuadFormat.headerX(header) >> 3 | QuadFormat.headerY(header) >> 3 << 1 | QuadFormat.headerZ(header) >> 3 << 2;
   }

   /** Copies one side's quads into {@code sorted} by eighth of the section, and notes how many are in each. */
   static void sortByEighth(int[] quads, int[] sorted, int start, int[] groupCounts, int dir) {
      int first = dir * EIGHTHS;
      Arrays.fill(groupCounts, first, first + EIGHTHS, 0);
      for (int q = 0; q < quads.length; q += ThoriumMesh.GRID_INTS) {
         groupCounts[first + eighth(quads[q])]++;
      }
      int[] next = new int[EIGHTHS];
      int at = start;
      for (int e = 0; e < EIGHTHS; e++) {
         next[e] = at;
         at += groupCounts[first + e] * ThoriumMesh.GRID_INTS;
      }
      for (int q = 0; q < quads.length; q += ThoriumMesh.GRID_INTS) {
         int e = eighth(quads[q]);
         System.arraycopy(quads, q, sorted, next[e], ThoriumMesh.GRID_INTS);
         next[e] += ThoriumMesh.GRID_INTS;
      }
   }

   static void countGroups(int[] grid, int[] dirCounts, int[] groupCounts) {
      int quad = 0;
      for (int dir = 0; dir < SIDES; dir++) {
         for (int end = quad + dirCounts[dir]; quad < end; quad++) {
            groupCounts[dir * EIGHTHS + eighth(grid[quad * ThoriumMesh.GRID_INTS])]++;
         }
      }
   }

   /**
    * The solid faces merged again by shape alone, since texture and light don't matter for what they hide, in the layout
    * of a grid quad's first word.
    */
   static int[] occluders(int[] grid) {
      if (grid.length == 0) {
         return NO_FACES;
      }
      int[] rows = OCCLUDER_ROWS.get(); // side, slice, v: a bit for each block along u; taking them out leaves it all 0
      for (int i = 0; i < grid.length; i += ThoriumMesh.GRID_INTS) {
         markOccluder(rows, grid[i]);
      }
      IntBuilder out = new IntBuilder();
      for (int row = 0; row < ROWS; row++) {
         while (rows[row] != 0) {
            out.add(takeOccluder(rows, row));
         }
      }
      return out.toArray();
   }

   private static void markOccluder(int[] rows, int header) {
      int dir = QuadFormat.headerDir(header);
      if ((header & QuadFormat.GRID_SKIP) != 0 || dir >= SIDES) {
         return;
      }
      int run = (1 << QuadFormat.headerWidth(header)) - 1 << (header >> U_AXIS[dir] * AXIS_BITS & 15);
      int slice = header >> AXIS[dir] * AXIS_BITS & 15;
      int row = (dir * SIZE + slice) * SIZE + (header >> V_AXIS[dir] * AXIS_BITS & 15);
      for (int v = 0; v < QuadFormat.headerHeight(header); v++) {
         rows[row + v] |= run;
      }
   }

   private static int takeOccluder(int[] rows, int row) {
      int u = Integer.numberOfTrailingZeros(rows[row]);
      int width = Integer.numberOfTrailingZeros(~(rows[row] >> u));
      int run = (1 << width) - 1 << u;
      int height = 0;
      do {
         rows[row + height] &= ~run;
         height++;
      } while (row % SIZE + height < SIZE && (rows[row + height] & run) == run);
      int dir = row / (SIZE * SIZE);
      int place = row / SIZE % SIZE << AXIS[dir] * AXIS_BITS | u << U_AXIS[dir] * AXIS_BITS | row % SIZE << V_AXIS[dir] * AXIS_BITS;
      return place | QuadFormat.gridHeader(0, 0, 0, dir, width, height, 0, false);
   }
}
