package dev.thorium.nativebridge;

import dev.thorium.cull.DepthPyramid;
import dev.thorium.cull.FaceRaster;
import dev.thorium.cull.SectionBoxes;
import java.lang.foreign.MemorySegment;

/** The Rust core's search for what is out of view or hidden. */
public final class NativeCulling {
  NativeCulling() {
    // Only NativeCore makes one.
  }

  /** What is in view, and where to write what shows of each section. */
  public static final class Frustum {
    private final float[] planes;
    private final long[] masks;

    /** Shares both arrays with the caller. */
    public Frustum(float[] planes, long[] masks) {
      this.planes = planes;
      this.masks = masks;
    }

    float[] planes() {
      return this.planes;
    }

    long[] masks() {
      return this.masks;
    }
  }

  private static int flag(boolean value) {
    return value ? 1 : 0;
  }

  /** Makes the smaller copies from the full size. */
  public void buildPyramid(DepthPyramid.Levels levels) {
    NativeLibrary.run(() -> {
      CoreFunctions.PYRAMID_BUILD.invokeExact(
          MemorySegment.ofArray(levels.data()),
          levels.data().length,
          MemorySegment.ofArray(levels.widths()),
          MemorySegment.ofArray(levels.heights()),
          MemorySegment.ofArray(levels.offsets()),
          levels.widths().length);
    });
  }

  /** Draws block faces into a small depth picture; returns how many covered any pixel. */
  public int raster(FaceRaster.Canvas canvas, FaceRaster.Faces faces) {
    return NativeLibrary.call(() ->
        (int)
            CoreFunctions.RASTER.invokeExact(
                MemorySegment.ofArray(canvas.depth()),
                canvas.width(),
                canvas.height(),
                MemorySegment.ofArray(canvas.matrix()),
                MemorySegment.ofArray(canvas.camera()),
                flag(canvas.zeroToOne()),
                MemorySegment.ofArray(faces.positions()),
                MemorySegment.ofArray(faces.starts()),
                faces.count(),
                MemorySegment.ofArray(faces.faces())));
  }

  /** Fills the frustum's masks; returns how many sections show. */
  public int cullSections(
      DepthPyramid.Levels levels, double[] params, SectionBoxes boxes, Frustum frustum) {
    return NativeLibrary.call(() ->
        (int)
            CoreFunctions.CULL_SECTIONS.invokeExact(
                MemorySegment.ofArray(levels.data()),
                levels.dataLength(),
                MemorySegment.ofArray(levels.widths()),
                MemorySegment.ofArray(levels.heights()),
                MemorySegment.ofArray(levels.offsets()),
                levels.count(),
                MemorySegment.ofArray(levels.matrix()),
                MemorySegment.ofArray(params),
                flag(levels.zeroToOne()),
                MemorySegment.ofArray(boxes.positions()),
                MemorySegment.ofArray(boxes.whole()),
                MemorySegment.ofArray(boxes.groups()),
                MemorySegment.ofArray(frustum.planes),
                boxes.count(),
                MemorySegment.ofArray(frustum.masks)));
  }

  /** Six numbers a box; sets those hidden to 1 in {@code out} and returns how many there are. */
  public int cullBoxes(DepthPyramid pyramid, double[] params, double[] boxes, byte[] out) {
    DepthPyramid.Levels levels = pyramid.levels();
    return NativeLibrary.call(() ->
        (int)
            CoreFunctions.CULL_BOXES.invokeExact(
                MemorySegment.ofArray(levels.data()),
                levels.dataLength(),
                MemorySegment.ofArray(levels.widths()),
                MemorySegment.ofArray(levels.heights()),
                MemorySegment.ofArray(levels.offsets()),
                levels.count(),
                MemorySegment.ofArray(levels.matrix()),
                MemorySegment.ofArray(params),
                flag(levels.zeroToOne()),
                MemorySegment.ofArray(boxes),
                out.length,
                MemorySegment.ofArray(out)));
  }
}
