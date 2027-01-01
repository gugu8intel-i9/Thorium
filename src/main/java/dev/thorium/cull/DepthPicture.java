package dev.thorium.cull;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** How deep the view was at each pixel, and from where it was taken. */
final class DepthPicture {
  private final float[] depth;
  private final int width;
  private final int height;
  private final View view;

  DepthPicture(float[] depth, int width, int height, View view) {
    this.depth = depth;
    this.width = width;
    this.height = height;
    this.view = view;
  }

  float[] depth() {
    return this.depth;
  }

  int width() {
    return this.width;
  }

  int height() {
    return this.height;
  }

  View view() {
    return this.view;
  }

  /** {@code zeroToOne}: whether depths run from 0 to 1 and not from -1. */
  record View(Matrix4f viewProjection, Vec3 camera, boolean zeroToOne) {}
}
