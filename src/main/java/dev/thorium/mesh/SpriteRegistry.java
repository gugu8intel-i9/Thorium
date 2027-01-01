package dev.thorium.mesh;

import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/** Numbers every texture that terrain is drawn with. */
public final class SpriteRegistry {
  private static final int SIDES = 4;
  private final Reference2IntMap<TextureAtlasSprite> ids = new Reference2IntOpenHashMap<>();
  private final List<float[]> places = new ArrayList<>();
  private final AtomicInteger version = new AtomicInteger();

  /** An empty one. */
  public SpriteRegistry() {
    this.ids.defaultReturnValue(-1);
  }

  synchronized int id(TextureAtlasSprite sprite) {
    int id = this.ids.getInt(sprite);
    if (id < 0) {
      id = this.places.size();
      this.places.add(new float[] {sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1()});
      this.ids.put(sprite, id);
      this.version.incrementAndGet();
    }
    return id;
  }

  /** Changes whenever a texture is added. */
  public int version() {
    return this.version.get();
  }

  /** Four numbers for each texture: its left, top, right and bottom edge in the atlas. */
  public synchronized float[] snapshotRects() {
    float[] rects = new float[this.places.size() * SIDES];
    for (int i = 0; i < rects.length; i++) {
      rects[i] = this.places.get(i / SIDES)[i % SIDES];
    }
    return rects;
  }
}
