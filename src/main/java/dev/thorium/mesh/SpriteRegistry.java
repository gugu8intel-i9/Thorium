package dev.thorium.mesh;

import dev.thorium.render.SpriteAnimation;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * Numbers every texture that terrain is drawn with. Those that stand still and have the usual size
 * also get a tile: a copy that repeats by itself, for whole block faces.
 */
public final class SpriteRegistry {
  private final int tileSize;
  private final Tiles tiles;
  private final Reference2IntMap<TextureAtlasSprite> ids = new Reference2IntOpenHashMap<>();
  private final List<Entry> entries = new ArrayList<>();
  private boolean closed;

  /** Where tiles come from. */
  @FunctionalInterface
  public interface Tiles {
    /** Takes note of a texture's number and place, and returns whether it has a tile now. */
    boolean note(int number, boolean repeats, float u, float v);
  }

  private record Entry(SpriteContents texture, boolean hasTile) {}

  /** An empty one. */
  public SpriteRegistry(int tileSize, Tiles tiles) {
    this.tileSize = tileSize;
    this.tiles = tiles;
    this.ids.defaultReturnValue(-1);
  }

  synchronized int id(TextureAtlasSprite sprite) {
    int id = this.ids.getInt(sprite);
    if (id < 0) {
      id = this.entries.size();
      this.ids.put(sprite, id);
      boolean tile =
          !this.closed && this.tiles.note(id, this.repeats(sprite), sprite.getU0(), sprite.getV0());
      this.entries.add(new Entry(sprite.contents(), tile));
    }
    return id;
  }

  private boolean repeats(TextureAtlasSprite sprite) {
    return !sprite.contents().isAnimated()
        && sprite.contents().width() == this.tileSize
        && sprite.contents().height() == this.tileSize;
  }

  synchronized boolean hasTile(int id) {
    return this.entries.get(id).hasTile;
  }

  /** This texture is in view. */
  public synchronized void see(int id) {
    if (this.entries.get(id).texture instanceof SpriteAnimation.Seen sprite) {
      SpriteAnimation.see(sprite);
    }
  }

  /** The world is gone; builders still at work must not change the next one's tiles. */
  public synchronized void close() {
    this.closed = true;
  }
}
