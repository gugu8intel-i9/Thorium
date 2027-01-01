package dev.thorium.world;

import dev.thorium.config.ThoriumConfig;
import dev.thorium.cull.HiZ;
import dev.thorium.cull.SectionBoxes;
import dev.thorium.mesh.MeshBounds;
import java.util.List;
import org.joml.Matrix4f;

/** Works out which groups of faces can show of each visible section. */
final class SectionCuller {
  private static final int FIRST_SECTIONS = 4096;
  private static final int AXES = 3;
  private static final int BOX = 2 * AXES;
  private static final int MATRIX_FLOATS = 16;
  private final float[] frustum = new float[MATRIX_FLOATS];
  private int[] positions;
  private long[] masks;
  private float[] whole;
  private byte[] groups;

  SectionCuller() {
    this.reserve(FIRST_SECTIONS);
  }

  private void reserve(int sections) {
    this.positions = new int[sections * AXES];
    this.masks = new long[sections];
    this.whole = new float[sections * BOX];
    this.groups = new byte[sections * MeshBounds.BOX_BYTES];
  }

  void cull(List<ThoriumSection> visible, Matrix4f viewProjection) {
    int count = visible.size();
    if (this.masks.length < count) {
      this.reserve(count * 2);
    }
    for (int i = 0; i < count; i++) {
      ThoriumSection section = visible.get(i);
      this.positions[i * AXES] = section.chunkX;
      this.positions[i * AXES + 1] = section.sectionY;
      this.positions[i * AXES + 2] = section.chunkZ;
      System.arraycopy(section.allBox, 0, this.whole, i * BOX, BOX);
      System.arraycopy(
          section.groupBoxes, 0, this.groups, i * MeshBounds.BOX_BYTES, MeshBounds.BOX_BYTES);
    }
    viewProjection.get(this.frustum);
    HiZ.INSTANCE.raster(visible, this.positions);
    HiZ.INSTANCE.cullSections(
        new SectionBoxes(this.positions, this.whole, this.groups, count),
        this.frustum,
        ThoriumConfig.get().sectionOcclusion,
        this.masks);
    for (int i = 0; i < count; i++) {
      visible.get(i).cullMask = this.masks[i];
    }
  }
}
