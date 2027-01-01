package dev.thorium.cull;

import dev.thorium.nativebridge.NativeCore;
import java.lang.foreign.MemorySegment;
import java.util.Arrays;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A depth picture with smaller and smaller copies, each keeping the farthest depth, to find quickly
 * whether a box is hidden.
 */
public final class DepthPyramid {
  private static final int FINE_TEXELS = 8;
  private static final int COARSE_TEXELS = 2;
  private static final int MATRIX_FLOATS = 16;
  private Levels levels = Levels.NONE;
  private Vec3 origin = Vec3.ZERO;
  private boolean valid;

  /** All sizes after one another in {@code data}, the full one first. */
  public static final class Levels {
    /** Hides nothing. */
    public static final Levels NONE = new Levels(new Sizes(0, 0), false);

    private final Sizes sizes;
    final float[] data;
    final float[] matrix;
    private final boolean zeroToOne;

    private Levels(Sizes sizes, boolean zeroToOne) {
      this(sizes, new float[Math.max(sizes.total, 1)], new float[MATRIX_FLOATS], zeroToOne);
    }

    private Levels(Sizes sizes, float[] data, float[] matrix, boolean zeroToOne) {
      this.sizes = sizes;
      this.data = data;
      this.matrix = matrix;
      this.zeroToOne = zeroToOne;
    }

    /** All the pictures, biggest first. */
    public MemorySegment data() {
      return MemorySegment.ofArray(this.data);
    }

    /** How wide each one is. */
    public int[] widths() {
      return this.sizes.widths;
    }

    /** How high each one is. */
    public int[] heights() {
      return this.sizes.heights;
    }

    /** Where each one begins in the data. */
    public int[] offsets() {
      return this.sizes.offsets;
    }

    /** Turns places in the world into places in the picture. */
    public MemorySegment matrix() {
      return MemorySegment.ofArray(this.matrix);
    }

    /** Whether depth goes from 0 to 1 instead of from -1 to 1. */
    public boolean zeroToOne() {
      return this.zeroToOne;
    }

    /** How much of the data is in use. */
    public int dataLength() {
      return this.count() == 0 ? 0 : this.data.length;
    }

    /** How many pictures there are. */
    public int count() {
      return this.widths()[0] == 0 ? 0 : this.widths().length;
    }

    private boolean fits(DepthPicture picture) {
      return this.widths()[0] == picture.width()
          && this.heights()[0] == picture.height()
          && this.zeroToOne == picture.view().zeroToOne();
    }
  }

  /** Each level half as wide and high as the one before, down to a single texel. */
  private static final class Sizes {
    private final int[] widths;
    private final int[] heights;
    private final int[] offsets;
    private final int total;

    Sizes(int width, int height) {
      int count = 1;
      while (width > 1 << (count - 1) || height > 1 << (count - 1)) {
        count++;
      }
      this.widths = halved(width, count);
      this.heights = halved(height, count);
      this.offsets = new int[count];
      int end = width * height;
      for (int i = 1; i < count; i++) {
        this.offsets[i] = end;
        end += this.widths[i] * this.heights[i];
      }
      this.total = end;
    }

    private static int[] halved(int size, int count) {
      int[] sizes = new int[count];
      sizes[0] = size;
      for (int i = 1; i < count; i++) {
        sizes[i] = (sizes[i - 1] + 1) / 2;
      }
      return sizes;
    }
  }

  void update(DepthPicture picture) {
    this.update(picture, NativeCore.get());
  }

  void update(DepthPicture picture, @Nullable NativeCore core) {
    if (!this.levels.fits(picture)) {
      this.levels =
          new Levels(new Sizes(picture.width(), picture.height()), picture.view().zeroToOne());
    }
    System.arraycopy(picture.depth(), 0, this.levels.data, 0, picture.width() * picture.height());
    if (core != null) {
      core.culling().buildPyramid(this.levels);
    } else {
      buildJava(this.levels);
    }
    picture.view().viewProjection().get(this.levels.matrix);
    this.origin = picture.view().camera();
    this.valid = true;
  }

  private static void buildJava(Levels levels) {
    for (int level = 1; level < levels.widths().length; level++) {
      int width = levels.widths()[level];
      for (int i = 0; i < width * levels.heights()[level]; i++) {
        levels.data[levels.offsets()[level] + i] =
            farthest(levels, level - 1, i % width, i / width);
      }
    }
  }

  /** The farthest of the up to four texels that one of the next level stands for. */
  private static float farthest(Levels levels, int level, int x, int y) {
    int width = levels.widths()[level];
    int x0 = Math.min(x * 2, width - 1);
    int x1 = Math.min(x * 2 + 1, width - 1);
    int row0 = levels.offsets()[level] + Math.min(y * 2, levels.heights()[level] - 1) * width;
    int row1 = levels.offsets()[level] + Math.min(y * 2 + 1, levels.heights()[level] - 1) * width;
    float[] data = levels.data;
    return Math.min(
        Math.min(data[row0 + x0], data[row0 + x1]), Math.min(data[row1 + x0], data[row1 + x1]));
  }

  /** The pictures as they are now. */
  public Levels levels() {
    return this.levels;
  }

  void invalidate() {
    this.valid = false;
  }

  boolean isValid() {
    return this.valid;
  }

  Vec3 origin() {
    return this.origin;
  }

  /** Where the picture was taken and where the camera is now, and what is too near to be hidden. */
  double[] params(Vec3 camera, double near) {
    return new double[] {
      this.origin.x, this.origin.y, this.origin.z, camera.x, camera.y, camera.z, near
    };
  }

  /** The Java version of the test in the Rust core. */
  boolean isOccluded(AABB box) {
    ScreenBox screen =
        this.valid ? ScreenBox.of(box.move(this.origin.reverse()), this.levels) : null;
    if (screen == null) {
      return false;
    }
    int coarse = this.levelFor(screen, COARSE_TEXELS);
    return this.hiddenAt(coarse, screen)
        || this.hiddenAt(this.levelFor(screen, FINE_TEXELS), screen);
  }

  private int levelFor(ScreenBox box, int mostTexels) {
    int level = 0;
    while (level < this.levels.widths().length - 1
        && ((box.x1() >> level) - (box.x0() >> level) >= mostTexels
            || (box.y1() >> level) - (box.y0() >> level) >= mostTexels)) {
      level++;
    }
    return level;
  }

  private boolean hiddenAt(int level, ScreenBox box) {
    int width = this.levels.widths()[level];
    int x1 = Math.min(box.x1() >> level, width - 1);
    int y1 = Math.min(box.y1() >> level, this.levels.heights()[level] - 1);
    for (int y = box.y0() >> level; y <= y1; y++) {
      int row = this.levels.offsets()[level] + y * width;
      for (int x = box.x0() >> level; x <= x1; x++) {
        if (this.levels.data[row + x] <= box.nearest()) {
          return false;
        }
      }
    }
    return true;
  }

  /** Forgets the smaller copies, to see whether they are made again. */
  Levels withoutSmallCopies() {
    float[] data = this.levels.data.clone();
    Arrays.fill(data, this.levels.widths()[0] * this.levels.heights()[0], data.length, -1.0F);
    return new Levels(this.levels.sizes, data, this.levels.matrix, this.levels.zeroToOne);
  }
}
