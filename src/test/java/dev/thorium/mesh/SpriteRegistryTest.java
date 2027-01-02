package dev.thorium.mesh;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class SpriteRegistryTest {
  private static final int SIZE = 16;
  private static final int ATLAS = 64;
  private static final Identifier NAME = Identifier.withDefaultNamespace("test");
  private final SpriteRegistry registry = new SpriteRegistry(new SpriteRegistry.Tiles(SIZE, 2));

  /** A texture at a place in an atlas of 64 x 64. */
  private static final class Sprite extends TextureAtlasSprite {
    private Sprite(int size, int x) {
      super(
          NAME,
          new SpriteContents(NAME, new FrameSize(size, size), new NativeImage(size, size, true)),
          ATLAS,
          ATLAS,
          x,
          0,
          0);
    }
  }

  private int tile(TextureAtlasSprite sprite) {
    return this.registry.tile(this.registry.id(sprite));
  }

  @Test
  void numbersTilesInTheOrderTheyComeUp() {
    assertEquals(0, this.tile(new Sprite(SIZE, 0)));
    assertEquals(1, this.tile(new Sprite(SIZE, SIZE)));
    assertEquals(List.of(new SpriteRegistry.Place(0.25F, 0.0F)), this.registry.places(1));
  }

  @Test
  void givesNoTileToAnotherSize() {
    assertEquals(SpriteRegistry.NO_TILE, this.tile(new Sprite(SIZE * 2, 0)));
  }

  @Test
  void givesNoTileOnceFull() {
    this.tile(new Sprite(SIZE, 0));
    this.tile(new Sprite(SIZE, 0));
    assertEquals(SpriteRegistry.NO_TILE, this.tile(new Sprite(SIZE, 0)));
  }
}
