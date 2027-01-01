package dev.thorium.entity;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.EnumSet;
import net.minecraft.client.model.geom.ModelPart.Cube;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class SolidTextureTest {
  private static final int SIZE = 16;
  private static final int SOLID = 0xFF336699;

  /** A box of 4 x 4 x 4, whose sides take up the top left 16 x 8 pixels of the texture. */
  private static BoxShape box() {
    return new BoxShape(
        new Cube(0, 0, 0, 0, 0, 4, 4, 4, 0, 0, 0, false, SIZE, SIZE, EnumSet.allOf(Direction.class))
            .polygons);
  }

  private static boolean coversWithClearPixel(int x, int y) {
    try (NativeImage image = new NativeImage(SIZE, SIZE, false)) {
      image.fillRect(0, 0, SIZE, SIZE, SOLID);
      image.setPixel(x, y, 0);
      return SolidTexture.of(image).covers(box());
    }
  }

  @Test
  void clearPixelsElsewhereDoNotMatter() {
    assertTrue(coversWithClearPixel(8, 12));
  }

  @Test
  void clearPixelsOnAnySideMatter() {
    assertFalse(coversWithClearPixel(5, 1));
    assertFalse(coversWithClearPixel(15, 7));
  }

  @Test
  void texturesThatReachOutsideAreNotTrusted() {
    try (NativeImage image = new NativeImage(SIZE, SIZE, false)) {
      image.fillRect(0, 0, SIZE, SIZE, SOLID);
      BoxShape tooBig =
          new BoxShape(
              new Cube(
                      SIZE,
                      0,
                      0,
                      0,
                      0,
                      4,
                      4,
                      4,
                      0,
                      0,
                      0,
                      false,
                      SIZE,
                      SIZE,
                      EnumSet.allOf(Direction.class))
                  .polygons);

      assertFalse(SolidTexture.of(image).covers(tooBig));
    }
  }
}
