package dev.thorium.cull;

import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/** The pixels a box covers, one more on each side, and the depth of its nearest corner. */
record ScreenBox(int x0, int y0, int x1, int y1, float nearest) {
  private static final int CORNERS = 8;
  private static final float LEAST_W = 0.05F;

  /** Returns null for a box that reaches behind the camera or off the picture. */
  @Nullable
  static ScreenBox of(AABB box, DepthPyramid.Levels levels) {
    Bounds bounds = new Bounds(levels.matrix(), levels.zeroToOne());
    for (int corner = 0; corner < CORNERS; corner++) {
      boolean inFront =
          bounds.add(
              (float) ((corner & 1) == 0 ? box.minX : box.maxX),
              (float) ((corner & 2) == 0 ? box.minY : box.maxY),
              (float) ((corner & 4) == 0 ? box.minZ : box.maxZ));
      if (!inFront) {
        return null;
      }
    }
    return bounds.offPicture() ? null : bounds.pixels(levels.widths()[0], levels.heights()[0]);
  }

  private static final class Bounds {
    private final float[] transform;
    private final boolean zeroToOne;
    private float minX = Float.POSITIVE_INFINITY;
    private float minY = Float.POSITIVE_INFINITY;
    private float maxX = Float.NEGATIVE_INFINITY;
    private float maxY = Float.NEGATIVE_INFINITY;
    private float nearest = Float.NEGATIVE_INFINITY;

    Bounds(float[] matrix, boolean zeroToOne) {
      this.transform = matrix;
      this.zeroToOne = zeroToOne;
    }

    private float row(int row, float x, float y, float z) {
      return this.transform[row] * x
          + this.transform[4 + row] * y
          + this.transform[8 + row] * z
          + this.transform[12 + row];
    }

    boolean add(float x, float y, float z) {
      float w = this.row(3, x, y, z);
      if (w <= LEAST_W) {
        return false;
      }
      float screenX = this.row(0, x, y, z) / w;
      float screenY = this.row(1, x, y, z) / w;
      this.minX = Math.min(this.minX, screenX);
      this.maxX = Math.max(this.maxX, screenX);
      this.minY = Math.min(this.minY, screenY);
      this.maxY = Math.max(this.maxY, screenY);
      float depth = this.row(2, x, y, z) / w;
      this.nearest = Math.max(this.nearest, this.zeroToOne ? depth : half(depth));
      return true;
    }

    private static float half(float value) {
      return value * 0.5F + 0.5F;
    }

    boolean offPicture() {
      return this.minX < -1.0F || this.minY < -1.0F || this.maxX > 1.0F || this.maxY > 1.0F;
    }

    ScreenBox pixels(int width, int height) {
      return new ScreenBox(
          Math.max(0, pixel(this.minX, width) - 1),
          Math.max(0, pixel(this.minY, height) - 1),
          Math.min(width - 1, pixel(this.maxX, width) + 1),
          Math.min(height - 1, pixel(this.maxY, height) + 1),
          this.nearest);
    }

    private static int pixel(float screen, int size) {
      return (int) Math.floor(half(screen) * size);
    }
  }
}
