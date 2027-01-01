package dev.thorium.mesh;

public final class QuadFormat {
  public static final int GRID_SKIP = 1 << 27;

  private QuadFormat() {}

  /** The first word of a grid quad, from {@link #place}, {@link #size} and {@link #texture}. */
  public static int gridHeader(int place, int dir, int size, int texture) {
    return place | dir << 12 | size << 15 | texture << 23;
  }

  /** Each from 0 to 15. */
  public static int place(int x, int y, int z) {
    return x | y << 4 | z << 8;
  }

  public static int size(int width, int height) {
    return (width - 1) | (height - 1) << 4;
  }

  public static int texture(int transform, boolean flip) {
    return transform | (flip ? 8 : 0);
  }

  public static int headerX(int h) {
    return h & 15;
  }

  public static int headerY(int h) {
    return h >> 4 & 15;
  }

  public static int headerZ(int h) {
    return h >> 8 & 15;
  }

  public static int headerDir(int h) {
    return h >> 12 & 7;
  }

  public static int headerWidth(int h) {
    return (h >> 15 & 15) + 1;
  }

  public static int headerHeight(int h) {
    return (h >> 19 & 15) + 1;
  }

  public static int headerTransform(int h) {
    return h >> 23 & 7;
  }

  public static boolean headerFlip(int h) {
    return (h >> 26 & 1) != 0;
  }

  public static int encodePosition(float p) {
    return Math.clamp((long) Math.round((p + 8.0F) * 2048.0F), 0, 65535);
  }

  public static float decodePosition(int packed) {
    return (packed & 65535) / 2048.0F - 8.0F;
  }

  public static int encodeUnorm(float value) {
    return Math.clamp((long) Math.round(value * 65535.0F), 0, 65535);
  }

  public static float transformU(int t, float s, float tt) {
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

  public static float transformV(int t, float s, float tt) {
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

  public static float canonicalS(int dir, float x, float y, float z) {
    return switch (dir) {
      case 0, 1, 3 -> x;
      case 2 -> 1.0F - x;
      case 4 -> z;
      default -> 1.0F - z;
    };
  }

  public static float canonicalT(int dir, float x, float y, float z) {
    return switch (dir) {
      case 0 -> 1.0F - z;
      case 1 -> z;
      default -> 1.0F - y;
    };
  }
}
