package dev.thorium.render;

import dev.thorium.mesh.MaterialRegistry;
import dev.thorium.mesh.SpriteRegistry;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * What the numbers in the quads stand for, a texture's place in the atlas and a colour, for the
 * shaders to look up.
 */
final class MaterialTable {
  private static final int FLOATS = 8;
  private static final int RECT = 4;
  private static final int ALPHA = 7;
  private static final int BYTES = FLOATS * Float.BYTES;
  private static final long FIRST = 4096L;
  private static final float FULL = 255.0F;
  private final GpuArena arena =
      new GpuArena("Thorium material table", BYTES, FIRST, GL30.GL_RGBA32F);
  private float[] entries = new float[0];
  private MaterialRegistry registry;
  private SpriteRegistry sprites;
  private int uploaded;

  int texture() {
    return this.arena.texture();
  }

  /** All entries so far, eight floats each, for turning quads into vertices. */
  float[] entries() {
    return this.entries;
  }

  void use(MaterialRegistry newMaterials, SpriteRegistry newSprites) {
    this.registry = newMaterials;
    this.sprites = newSprites;
    this.uploaded = 0;
  }

  /** Uploads the materials found since the last time. */
  void sync() {
    int count = this.registry.count();
    if (count == this.uploaded) {
      return;
    }
    if (this.entries.length < count * FLOATS) {
      this.entries = Arrays.copyOf(this.entries, Math.max(count * FLOATS, this.entries.length * 2));
    }
    int[] added = this.registry.entries(this.uploaded, count);
    float[] rects = this.sprites.snapshotRects();
    for (int i = 0; i < count - this.uploaded; i++) {
      int at = (this.uploaded + i) * FLOATS;
      int rgb = added[i * 2 + 1];
      System.arraycopy(rects, added[i * 2] * RECT, this.entries, at, RECT);
      this.entries[at + RECT] = (rgb >> 16 & 0xFF) / FULL;
      this.entries[at + RECT + 1] = (rgb >> 8 & 0xFF) / FULL;
      this.entries[at + RECT + 2] = (rgb & 0xFF) / FULL;
      this.entries[at + ALPHA] = 1.0F;
    }
    int length = (count - this.uploaded) * FLOATS;
    ByteBuffer data = MemoryUtil.memAlloc(length * Float.BYTES);
    data.asFloatBuffer().put(this.entries, this.uploaded * FLOATS, length);
    this.arena.ensureCapacity(count);
    this.arena.upload(this.uploaded, data);
    MemoryUtil.memFree(data);
    this.uploaded = count;
  }
}
