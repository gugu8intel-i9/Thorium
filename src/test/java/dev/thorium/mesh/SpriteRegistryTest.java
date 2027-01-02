package dev.thorium.mesh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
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
  private final List<Float> places = new ArrayList<>();
  private final SpriteRegistry registry = new SpriteRegistry(SIZE, this::note);

  private boolean note(int unusedNumber, boolean repeats, float u, float unusedV) {
    return repeats && this.places.add(u);
  }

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

  private boolean hasTile(TextureAtlasSprite sprite) {
    return this.registry.hasTile(this.registry.id(sprite));
  }

  @Test
  void asksOnceForEachTexture() {
    try (Sprite sprite = new Sprite(SIZE, SIZE)) {
      assertTrue(this.hasTile(sprite));
      assertTrue(this.hasTile(sprite));
    }
    assertEquals(List.of(0.25F), this.places);
  }

  @Test
  void givesNoTileToOtherSizes() {
    assertFalse(this.hasTile(new Sprite(SIZE * 2, 0)));
  }

  @Test
  void leavesTheNextWorldAloneOnceClosed() {
    this.registry.close();
    assertFalse(this.hasTile(new Sprite(SIZE, 0)));
    assertEquals(List.of(), this.places);
  }
}
