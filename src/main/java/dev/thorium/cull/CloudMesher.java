package dev.thorium.cull;

import java.nio.ByteBuffer;
import java.util.Arrays;
import net.minecraft.client.renderer.CloudRenderer.TextureData;

/**
 * Builds the clouds from larger faces than Minecraft's one per 12 x 12 block cell. Five bytes a
 * face: cell / 2 (x, z), direction and flags, size in cells (x, z); read by thorium:core/clouds.
 */
public final class CloudMesher {
  public static final int FACE_BYTES = 5;

  /**
   * Fog is worked out at a face's corners, so faces stay small enough for that to be right in
   * between.
   */
  private static final int CAP = 8;

  private static final int WALL = 4;
  private static final int DOWN = 0;
  private static final int UP = 1;
  private static final int SIDES = 6;
  private static final int INSIDE = 16;
  private static final int TOP_COLOUR = 32;
  // Cell bits: a cloud is here, its open sides (Minecraft's order), its flat side is done.
  private static final int HERE = 1;
  private static final int OPEN_SIDES = 15;
  private static final int DONE = 32;

  private static final Wall NORTH = new Wall(16, 2, true);
  private static final Wall SOUTH = new Wall(4, 3, true);
  private static final Wall WEST = new Wall(2, 4, false);
  private static final Wall EAST = new Wall(8, 5, false);

  private byte[] cells = new byte[0];
  private int[] ringOrder = new int[0];
  private int radius = -1;
  private int size;

  /** One of the four sides: its bit in a cell, its direction, and whether it runs along x. */
  private record Wall(int open, int direction, boolean alongX) {}

  /** What the camera sees of the clouds' thickness: none when they are flat. */
  public enum Seen {
    FLAT(DOWN | TOP_COLOUR),
    FROM_ABOVE(UP),
    FROM_BELOW(DOWN);

    private final int face;

    Seen(int face) {
      this.face = face;
    }
  }

  /** The cell the camera is in, how many cells around it to draw, and how it sees them. */
  public record Spot(int x, int z, int radius, Seen seen) {}

  /**
   * For views from above or below; inside the clouds the order of faces matters more, so
   * Minecraft's way stays.
   */
  public void build(ByteBuffer faces, TextureData clouds, Spot spot, CloudView view) {
    if (this.radius != spot.radius) {
      this.makeOrder(spot.radius);
    }
    for (int z = 0; z < this.size; z++) {
      this.fillRow(z, clouds, spot, view);
    }
    // The flat side facing the camera hides the rest wherever they overlap, so it goes first, in
    // any order.
    for (int z = 0; z < this.size; z++) {
      int x = 0;
      while (x < this.size) {
        x += this.free(z * this.size + x) ? this.flat(faces, x, z, spot.seen.face) : 1;
      }
    }
    if (spot.seen != Seen.FLAT) {
      // Near to far, like Minecraft: a wall must be drawn before those it hides, because they are
      // see-through.
      for (int at : this.ringOrder) {
        if ((this.cells[at] & HERE) != 0) {
          this.walls(faces, at);
        }
      }
    }
  }

  private void fillRow(int row, TextureData clouds, Spot spot, CloudView view) {
    int z = row - this.radius;
    int from = Math.floorMod(spot.z + z, clouds.height()) * clouds.width();
    for (int i = 0; i < this.size; i++) {
      int x = i - this.radius;
      long cell = clouds.cells()[from + Math.floorMod(spot.x + x, clouds.width())];
      boolean here = cell != 0L && x * x + z * z <= this.radius * this.radius && view.mayShow(x, z);
      this.cells[row * this.size + i] = (byte) (here ? HERE | (cell & OPEN_SIDES) << 1 : 0);
    }
  }

  private boolean free(int at) {
    return (this.cells[at] & (HERE | DONE)) == HERE;
  }

  /** The largest free rectangle from this cell, wide first; returns its width. */
  private int flat(ByteBuffer out, int x, int z, int face) {
    int width = 1;
    while (width < CAP && x + width < this.size && this.free(z * this.size + x + width)) {
      width++;
    }
    int depth = 1;
    while (depth < CAP
        && z + depth < this.size
        && this.freeRow((z + depth) * this.size + x, width)) {
      depth++;
    }
    for (int row = z; row < z + depth; row++) {
      for (int at = row * this.size + x; at < row * this.size + x + width; at++) {
        this.cells[at] |= DONE;
      }
    }
    put(out, x - this.radius, z - this.radius, face);
    put(out, width, depth);
    return width;
  }

  private boolean freeRow(int at, int length) {
    for (int i = 0; i < length; i++) {
      if (!this.free(at + i)) {
        return false;
      }
    }
    return true;
  }

  private void walls(ByteBuffer out, int at) {
    int x = at % this.size - this.radius;
    int z = at / this.size - this.radius;
    if (z != 0) {
      this.wall(out, at, z > 0 ? NORTH : SOUTH);
    }
    if (x != 0) {
      this.wall(out, at, x > 0 ? WEST : EAST);
    }
    if (Math.abs(x) <= 1 && Math.abs(z) <= 1) {
      for (int direction = 0; direction < SIDES; direction++) {
        put(out, x, z, direction | INSIDE);
        put(out, 1, 1);
      }
    }
  }

  /**
   * One wall with the open walls that continue it away from the camera, marked closed as they are
   * used.
   */
  private void wall(ByteBuffer out, int at, Wall wall) {
    if ((this.cells[at] & wall.open) == 0) {
      return;
    }
    int x = at % this.size - this.radius;
    int z = at / this.size - this.radius;
    int along = wall.alongX ? x : z;
    int step = along < 0 ? -1 : 1;
    int stride = wall.alongX ? step : step * this.size;
    int limit = Math.min(WALL, this.radius - Math.abs(along) + 1);
    int length = 0;
    while (length < limit && (this.cells[at + length * stride] & wall.open) != 0) {
      this.cells[at + length * stride] &= (byte) ~wall.open;
      length++;
    }
    int first = step < 0 ? along - length + 1 : along;
    if (wall.alongX) {
      put(out, first, z, wall.direction);
      put(out, length, 1);
    } else {
      put(out, x, first, wall.direction);
      put(out, 1, length);
    }
  }

  /** The first half of a face: its cell, and its direction with the flags. */
  private static void put(ByteBuffer out, int x, int z, int directionAndFlags) {
    int flags = directionAndFlags | (x & 1) << 7 | (z & 1) << 6;
    out.put((byte) (x >> 1)).put((byte) (z >> 1)).put((byte) flags);
  }

  /** The second half: its size. */
  private static void put(ByteBuffer out, int width, int depth) {
    out.put((byte) width).put((byte) depth);
  }

  private void makeOrder(int newRadius) {
    this.radius = newRadius;
    this.size = 2 * newRadius + 1;
    this.cells = new byte[this.size * this.size];
    long[] keyed = new long[this.cells.length];
    for (int i = 0; i < keyed.length; i++) {
      int distance = Math.abs(i % this.size - newRadius) + Math.abs(i / this.size - newRadius);
      keyed[i] = (long) distance << 32 | i;
    }
    Arrays.sort(keyed);
    this.ringOrder = Arrays.stream(keyed).mapToInt(key -> (int) key).toArray();
  }
}
