package dev.thorium.mesh;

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
  static final int NO_TILE = -1;
  private final Tiles limits;
  private final Reference2IntMap<TextureAtlasSprite> ids = new Reference2IntOpenHashMap<>();
  private final List<Integer> tiles = new ArrayList<>();
  private final List<Place> places = new ArrayList<>();

  /** How large tiles are, in pixels each way, and how many there may be. */
  public record Tiles(int size, int most) {}

  /** Where the texture of a tile is in the atlas, from 0 to 1. */
  public record Place(float u, float v) {}

  /** An empty one. */
  public SpriteRegistry(Tiles limits) {
    this.limits = limits;
    this.ids.defaultReturnValue(-1);
  }

  synchronized int id(TextureAtlasSprite sprite) {
    int id = this.ids.getInt(sprite);
    if (id < 0) {
      id = this.tiles.size();
      this.ids.put(sprite, id);
      this.tiles.add(this.fits(sprite.contents()) ? this.places.size() : NO_TILE);
      if (this.tiles.get(id) != NO_TILE) {
        this.places.add(new Place(sprite.getU0(), sprite.getV0()));
      }
    }
    return id;
  }

  private boolean fits(SpriteContents texture) {
    return !texture.isAnimated()
        && texture.width() == this.limits.size
        && texture.height() == this.limits.size
        && this.places.size() < this.limits.most;
  }

  /** How large tiles are and how many there may be. */
  public Tiles limits() {
    return this.limits;
  }

  /** The tile of a texture, or {@link #NO_TILE}. */
  public synchronized int tile(int id) {
    return this.tiles.get(id);
  }

  /** Where the tiles from a number on come from. */
  public synchronized List<Place> places(int from) {
    return List.copyOf(this.places.subList(from, this.places.size()));
  }
}
