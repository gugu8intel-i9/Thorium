package dev.thorium.render;

import dev.thorium.world.ThoriumSection;

/** On the graphics card: the order in which each section's see-through faces are drawn. */
final class IndexLists {
  private static final long FIRST_INDICES = 1L << 20;

  /** The two triangles of a quad. */
  private static final int[] QUAD_INDICES = {0, 1, 2, 0, 2, 3};

  private static final int CORNERS = 4;
  private final GpuArena arena =
      new GpuArena("Thorium index arena", Integer.BYTES, FIRST_INDICES, 0);

  int buffer() {
    return this.arena.buffer();
  }

  void upload(ThoriumSection section, int[] order) {
    int[] data = new int[order.length * QUAD_INDICES.length];
    for (int i = 0; i < data.length; i++) {
      data[i] = order[i / QUAD_INDICES.length] * CORNERS + QUAD_INDICES[i % QUAD_INDICES.length];
    }
    long offset = data.length == 0 ? -1L : this.arena.allocate(data.length, Long.MAX_VALUE);
    this.free(section);
    if (offset >= 0L) {
      this.arena.upload(offset, data);
      section.indexOffset = offset;
      section.indexCount = data.length;
    }
  }

  void free(ThoriumSection section) {
    if (section.indexOffset >= 0L) {
      this.arena.free(section.indexOffset, section.indexCount);
      section.indexOffset = -1L;
      section.indexCount = 0;
    }
  }
}
