package dev.thorium.mesh;

/** Where on a texture a place on a block face is, and the eight ways textures are turned. */
final class QuadFormat {
  private QuadFormat() {}

  static float transformU(int t, float s, float tt) {
    return switch (t) {
      case 0 -> s;
      case 1 -> tt;
      case 2 -> 1.0F - s;
      case 3 -> 1.0F - tt;
      case 4 -> 1.0F - s;
      case 5 -> tt;
      case 6 -> s;
      default -> 1.0F - tt;
    };
  }

  static float transformV(int t, float s, float tt) {
    return switch (t) {
      case 0 -> tt;
      case 1 -> 1.0F - s;
      case 2 -> 1.0F - tt;
      case 3 -> s;
      case 4 -> tt;
      case 5 -> s;
      case 6 -> 1.0F - tt;
      default -> 1.0F - s;
    };
  }

  static float canonicalS(int dir, float x, float y, float z) {
    return switch (dir) {
      case 0, 1, 3 -> x;
      case 2 -> 1.0F - x;
      case 4 -> z;
      default -> 1.0F - z;
    };
  }

  static float canonicalT(int dir, float x, float y, float z) {
    return switch (dir) {
      case 0 -> 1.0F - z;
      case 1 -> z;
      default -> 1.0F - y;
    };
  }
}
