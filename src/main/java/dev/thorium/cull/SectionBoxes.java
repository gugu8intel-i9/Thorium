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

  /** Shares the arrays with the caller. */
  public SectionBoxes(int[] positions, float[] whole, byte[] groups, int count) {
    this.positions = positions;
    this.whole = whole;
    this.groups = groups;
    this.count = count;
  }

  /** Three coordinates for each section. */
  public int[] positions() {
    return this.positions;
  }

  /** The box round everything in each section. */
  public float[] whole() {
    return this.whole;
  }

  /** The boxes round each part of a section. */
  public byte[] groups() {
    return this.groups;
  }

  /** How many sections there are. */
  public int count() {
    return this.count;
  }
}
