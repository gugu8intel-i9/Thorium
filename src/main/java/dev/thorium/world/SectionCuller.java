package dev.thorium.world;

import dev.thorium.config.ThoriumConfig;
import dev.thorium.cull.HiZ;
import dev.thorium.cull.SectionBoxes;
import java.util.List;
import org.joml.Matrix4f;

/** Works out which groups of faces can show of each visible section. */
final class SectionCuller {
  private static final int MATRIX_FLOATS = 16;
  private final float[] frustum = new float[MATRIX_FLOATS];
  private final SectionBoxes boxes = new SectionBoxes();
  private long[] masks = new long[0];

  void cull(List<ThoriumSection> visible, Matrix4f viewProjection) {
    int count = visible.size();
    if (this.masks.length < count) {
      this.masks = new long[count * 2];
    }
    this.boxes.gather(visible);
    viewProjection.get(this.frustum);
    HiZ.INSTANCE.raster(visible, this.boxes);
    HiZ.INSTANCE.cullSections(
        this.boxes, this.frustum, ThoriumConfig.get().sectionOcclusion, this.masks);
    for (int i = 0; i < count; i++) {
      visible.get(i).cullMask = this.masks[i];
    }
  }
}
