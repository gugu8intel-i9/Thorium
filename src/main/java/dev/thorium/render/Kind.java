package dev.thorium.render;

import dev.thorium.mesh.ThoriumMesh;

/**
 * The five kinds of faces. Each is stored apart and drawn with its own shader; the Rust core uses
 * the same numbers.
 */
final class Kind {
  static final int GRID_SOLID = 0;
  static final int GRID_CUTOUT = 1;
  static final int FREE_SOLID = 2;
  static final int FREE_CUTOUT = 3;
  static final int TRANSLUCENT = 4;
  static final int COUNT = 5;
  static final int GRID_UNIT_BYTES = ThoriumMesh.GRID_INTS * Integer.BYTES;

  /** A free quad takes two units. */
  static final int UNITS_PER_FREE_QUAD = 2;

  private static final int FREE_UNIT_BYTES =
      ThoriumMesh.FREE_INTS * Integer.BYTES / UNITS_PER_FREE_QUAD;
  private static final int FACE_VERTEX_BYTES = 16;
  private static final int FREE_VERTEX_BYTES = 24;
  private static final int CORNERS = 4;
  private static final String[] NAMES = {
    "grid solid", "grid cutout", "free solid", "free cutout", "translucent"
  };

  private Kind() {}

  static boolean isGrid(int kind) {
    return kind <= GRID_CUTOUT;
  }

  static String label(int kind) {
    return NAMES[kind];
  }

  static int unitBytes(int kind) {
    return isGrid(kind) ? GRID_UNIT_BYTES : FREE_UNIT_BYTES;
  }

  /** What a unit takes as plain vertices, which tier C draws from. */
  static int vertexUnitBytes(int kind) {
    return CORNERS * (isGrid(kind) ? FACE_VERTEX_BYTES : FREE_VERTEX_BYTES / UNITS_PER_FREE_QUAD);
  }

  static int[] data(ThoriumMesh mesh, int kind) {
    return isGrid(kind) ? mesh.grid[kind] : mesh.free[kind - FREE_SOLID];
  }
}
