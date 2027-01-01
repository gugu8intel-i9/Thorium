package dev.thorium.cull;

import dev.thorium.mesh.MeshBounds;
import dev.thorium.world.ThoriumSection;
import java.lang.foreign.MemorySegment;
import java.util.List;

/**
 * Sections to cull: three coordinates each, the box around all their faces and the boxes around
 * each group of them.
 */
public final class SectionBoxes {
  private static final int FIRST_SECTIONS = 4096;
  private static final int AXES = 3;
  private int[] positions;
  private float[] whole;
  private byte[] groups;
  private int count;

  /** Starts empty. */
  public SectionBoxes() {
    this.reserve(FIRST_SECTIONS);
  }

  private void reserve(int sections) {
    this.positions = new int[sections * AXES];
    this.whole = new float[sections * 2 * AXES];
    this.groups = new byte[sections * MeshBounds.BOX_BYTES];
  }

  /** Replaces what is in it with these sections. */
  public void gather(List<ThoriumSection> sections) {
    this.count = sections.size();
    if (this.positions.length < this.count * AXES) {
      this.reserve(this.count * 2);
    }
    for (int i = 0; i < this.count; i++) {
      ThoriumSection section = sections.get(i);
      this.positions[i * AXES] = section.chunkX;
      this.positions[i * AXES + 1] = section.sectionY;
      this.positions[i * AXES + 2] = section.chunkZ;
      section.copyBoxes(i, this.whole, this.groups);
    }
  }

  /** Three coordinates for each section. */
  public MemorySegment positions() {
    return MemorySegment.ofArray(this.positions);
  }

  /** The box round everything in each section. */
  public MemorySegment whole() {
    return MemorySegment.ofArray(this.whole);
  }

  /** The boxes round each part of a section. */
  public MemorySegment groups() {
    return MemorySegment.ofArray(this.groups);
  }

  /** How many sections there are. */
  public int count() {
    return this.count;
  }
}
