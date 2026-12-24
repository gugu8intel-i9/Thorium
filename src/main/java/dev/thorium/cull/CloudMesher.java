package dev.thorium.cull;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Builds the clouds from larger faces than Minecraft's one per 12 x 12 block cell. Five bytes a face: cell / 2 (x, z),
 * direction and flags, size in cells (x, z); read by thorium:core/clouds.
 */
public final class CloudMesher {
   public static final int FACE_BYTES = 5;
   /** Fog is worked out at a face's corners, so faces stay small enough for that to be right in between. */
   private static final int CAP = 8;
   private static final int WALL = 4;
   private static final int DOWN = 0;
   private static final int UP = 1;
   private static final int NORTH = 2;
   private static final int SOUTH = 3;
   private static final int WEST = 4;
   private static final int EAST = 5;
   private static final int INSIDE = 16;
   private static final int TOP_COLOUR = 32;
   // Grid bits: a cloud is here, its open sides (Minecraft's order), its flat side is done.
   private static final int HERE = 1;
   private static final int OPEN_WEST = 2;
   private static final int OPEN_SOUTH = 4;
   private static final int OPEN_EAST = 8;
   private static final int OPEN_NORTH = 16;
   private static final int DONE = 32;

   private byte[] cells = new byte[0];
   private int[] ringOrder = new int[0];
   private int orderRadius = -1;

   /** For views from above or below; inside the clouds the order of faces matters more, so Minecraft's way stays. */
   public void build(ByteBuffer out, long[] texture, int width, int height, int centerX, int centerZ, boolean above, boolean walls, int radius, CloudView view) {
      int size = 2 * radius + 1;
      if (this.orderRadius != radius) {
         this.makeOrder(radius, size);
      }
      this.fill(texture, width, height, centerX, centerZ, radius, size, view);
      // The flat side facing the camera hides the rest wherever they overlap, so it goes first, in any order.
      int flat = walls ? (above ? UP : DOWN) : DOWN | TOP_COLOUR;
      for (int z = 0; z < size; z++) {
         for (int x = 0; x < size; x++) {
            if (this.free(z * size + x)) {
               x += this.flat(out, x, z, size, radius, flat) - 1;
            }
         }
      }
      if (!walls) {
         return;
      }
      // Near to far, like Minecraft: a wall must be drawn before those it hides, because they are see-through.
      for (int at : this.ringOrder) {
         if ((this.cells[at] & HERE) == 0) {
            continue;
         }
         int x = at % size - radius;
         int z = at / size - radius;
         if (z != 0) {
            this.wall(out, at, x, z, size, z > 0 ? OPEN_NORTH : OPEN_SOUTH, z > 0 ? NORTH : SOUTH, true);
         }
         if (x != 0) {
            this.wall(out, at, x, z, size, x > 0 ? OPEN_WEST : OPEN_EAST, x > 0 ? WEST : EAST, false);
         }
         if (Math.abs(x) <= 1 && Math.abs(z) <= 1) {
            for (int direction = 0; direction < 6; direction++) {
               face(out, x, z, direction | INSIDE, 1, 1);
            }
         }
      }
   }

   private void fill(long[] texture, int width, int height, int centerX, int centerZ, int radius, int size, CloudView view) {
      for (int z = -radius; z <= radius; z++) {
         int row = Math.floorMod(centerZ + z, height) * width;
         int column = Math.floorMod(centerX - radius, width);
         for (int x = -radius; x <= radius; x++) {
            long cell = texture[row + column];
            if (++column == width) {
               column = 0;
            }
            boolean here = cell != 0L && x * x + z * z <= radius * radius && view.mayShow(x, z);
            this.cells[(z + radius) * size + x + radius] = (byte)(here ? HERE | (cell & 15L) << 1 : 0);
         }
      }
   }

   private boolean free(int at) {
      return (this.cells[at] & (HERE | DONE)) == HERE;
   }

   /** The largest free rectangle from this cell, wide first; returns its width. */
   private int flat(ByteBuffer out, int x, int z, int size, int radius, int flat) {
      int w = 1;
      while (w < CAP && x + w < size && this.free(z * size + x + w)) {
         w++;
      }
      int d = 1;
      while (d < CAP && z + d < size && this.freeRow((z + d) * size + x, w)) {
         d++;
      }
      for (int j = 0; j < d; j++) {
         for (int i = 0; i < w; i++) {
            this.cells[(z + j) * size + x + i] |= DONE;
         }
      }
      face(out, x - radius, z - radius, flat, w, d);
      return w;
   }

   private boolean freeRow(int at, int length) {
      for (int i = 0; i < length; i++) {
         if (!this.free(at + i)) {
            return false;
         }
      }
      return true;
   }

   /** One wall with the open walls that continue it away from the camera, marked closed as they are used. */
   private void wall(ByteBuffer out, int at, int x, int z, int size, int side, int direction, boolean alongX) {
      if ((this.cells[at] & side) == 0) {
         return;
      }
      int along = alongX ? x : z;
      int step = along < 0 ? -1 : 1;
      int stride = alongX ? step : step * size;
      int limit = Math.min(WALL, size / 2 - Math.abs(along) + 1);
      int length = 0;
      while (length < limit && (this.cells[at + length * stride] & side) != 0) {
         this.cells[at + length * stride] &= (byte)~side;
         length++;
      }
      int first = step < 0 ? along - length + 1 : along;
      face(out, alongX ? first : x, alongX ? z : first, direction, alongX ? length : 1, alongX ? 1 : length);
   }

   private static void face(ByteBuffer out, int x, int z, int directionAndFlags, int w, int d) {
      int flags = directionAndFlags | (x & 1) << 7 | (z & 1) << 6;
      out.put((byte)(x >> 1)).put((byte)(z >> 1)).put((byte)flags).put((byte)w).put((byte)d);
   }

   private void makeOrder(int radius, int size) {
      this.orderRadius = radius;
      this.cells = new byte[size * size];
      long[] keyed = new long[size * size];
      for (int i = 0; i < keyed.length; i++) {
         keyed[i] = (long)(Math.abs(i % size - radius) + Math.abs(i / size - radius)) << 32 | i;
      }
      Arrays.sort(keyed);
      this.ringOrder = Arrays.stream(keyed).mapToInt(k -> (int)k).toArray();
   }
}
