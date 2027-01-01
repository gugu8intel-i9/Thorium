package dev.thorium.cull;

import dev.thorium.nativebridge.NativeCulling;
import dev.thorium.world.ThoriumSection;
import java.util.List;

/** Draws the nearest solid faces on the processor, as a depth picture to find what they hide. */
public final class FaceRaster {
  private static final int WIDTH = 256;
  private static final int HEIGHT = 144;
  private static final int MOST_FACES = 16_384;
  private static final int FIRST_SECTIONS = 256;
  private static final int MATRIX_FLOATS = 16;
  private final float[] depth = new float[WIDTH * HEIGHT];
  private final int[] faces = new int[MOST_FACES];
  private final float[] matrix = new float[MATRIX_FLOATS];
  private int[] starts = new int[FIRST_SECTIONS];

  /**
   * {@code faces}: where those of each section begin in {@code starts}, one more at the end. {@code
   * positions}: three coordinates for each section.
   */
  public static final class Faces {
    private final int[] positions;
    private final int[] starts;
    private final int count;
    private final int[] faces;

    Faces(int[] positions, int[] starts, int count, int[] faces) {
      this.positions = positions;
      this.starts = starts;
      this.count = count;
      this.faces = faces;
    }

    /** Three coordinates for each section. */
    public int[] positions() {
      return this.positions;
    }

    /** Where each section's faces begin, and one more at the end. */
    public int[] starts() {
      return this.starts;
    }

    /** How many sections there are. */
    public int count() {
      return this.count;
    }

    /** The faces of all sections, one after the other. */
    public int[] faces() {
      return this.faces;
    }
  }

  /** What to draw into, and from where. */
  public static final class Canvas {
    private final float[] depth;
    private final float[] matrix;
    private final double[] camera;
    private final boolean zeroToOne;

    Canvas(float[] depth, float[] matrix, double[] camera, boolean zeroToOne) {
      this.depth = depth;
      this.matrix = matrix;
      this.camera = camera;
      this.zeroToOne = zeroToOne;
    }

    /** The picture, row by row. */
    public float[] depth() {
      return this.depth;
    }

    /** The picture's width. */
    public int width() {
      return WIDTH;
    }

    /** The picture's height. */
    public int height() {
      return HEIGHT;
    }

    /** Turns places in the world into places in the picture. */
    public float[] matrix() {
      return this.matrix;
    }

    /** Where the camera is. */
    public double[] camera() {
      return this.camera;
    }

    /** Whether depth goes from 0 to 1 instead of from -1 to 1. */
    public boolean zeroToOne() {
      return this.zeroToOne;
    }
  }

  /** The visible sections come nearest first, with three coordinates each. */
  DepthPicture draw(
      NativeCulling culling,
      List<ThoriumSection> visible,
      int[] positions,
      DepthPicture.View view) {
    Faces nearest = this.gather(visible, positions);
    double[] camera = {view.camera().x, view.camera().y, view.camera().z};
    view.viewProjection().get(this.matrix);
    culling.raster(new Canvas(this.depth, this.matrix, camera, view.zeroToOne()), nearest);
    return new DepthPicture(this.depth, WIDTH, HEIGHT, view);
  }

  private Faces gather(List<ThoriumSection> visible, int[] positions) {
    if (this.starts.length <= visible.size()) {
      this.starts = new int[visible.size() * 2];
    }
    int total = 0;
    int count = 0;
    while (count < visible.size()) {
      int[] added = visible.get(count).occluders;
      if (total + added.length > MOST_FACES) {
        break;
      }
      this.starts[count] = total;
      System.arraycopy(added, 0, this.faces, total, added.length);
      total += added.length;
      count++;
    }
    this.starts[count] = total;
    return new Faces(positions, this.starts, count, this.faces);
  }
}
