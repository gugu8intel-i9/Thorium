package dev.thorium.mesh;

/** The blocks of a section and one more on every side, in one row. */
public final class Grid {
  public static final int SIZE = 18;
  public static final int VOLUME = 5832;
  public static final int ROWS = 324;

  private Grid() {}

  /** Where a block is in the row; coordinates start one block outside the section. */
  public static int index(int x, int y, int z) {
    return row(y, z) * SIZE + x;
  }

  static int row(int y, int z) {
    return y * SIZE + z;
  }

  static boolean contains(int x, int y, int z) {
    return Math.min(x, Math.min(y, z)) >= 0 && Math.max(x, Math.max(y, z)) < SIZE;
  }
}
