package dev.thorium.cull;

/**
 * Sections to cull: three coordinates each, the box around all their faces and the boxes around
 * each group of them.
 */
public final class SectionBoxes {
  private final int[] positions;
  private final float[] whole;
  private final byte[] groups;
  private final int count;

  public SectionBoxes(int[] positions, float[] whole, byte[] groups, int count) {
    this.positions = positions;
    this.whole = whole;
    this.groups = groups;
    this.count = count;
  }

  public int[] positions() {
    return this.positions;
  }

  public float[] whole() {
    return this.whole;
  }

  public byte[] groups() {
    return this.groups;
  }

  public int count() {
    return this.count;
  }
}
