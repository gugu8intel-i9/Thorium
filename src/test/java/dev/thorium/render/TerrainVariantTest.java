package dev.thorium.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TerrainVariantTest {
  @Test
  void readsBackWhatItWrote() {
    TerrainVariant variant =
        TerrainVariant.DEFAULT
            .withMergeGap(-1)
            .withDummyAttribute(true)
            .withSampling(TerrainVariant.SIMPLE_MIP)
            .withRegions(true)
            .withFlat(false)
            .withMerge(true)
            .withPieces(true);
    assertEquals(variant, TerrainVariant.decode(variant.encode()));
  }

  @Test
  void leavesUnchosenSettingsOutOfTheText() {
    assertEquals("gap256 attr0 samp0 reg0", TerrainVariant.DEFAULT.encode());
  }

  @Test
  void fallsBackWhenTheTextIsMissingOrBroken() {
    assertEquals(TerrainVariant.DEFAULT, TerrainVariant.decode(null));
    assertEquals(TerrainVariant.DEFAULT, TerrainVariant.decode(" "));
    assertEquals(TerrainVariant.DEFAULT, TerrainVariant.decode("gap64 samp"));
  }

  @Test
  void skipsSettingsItDoesNotKnow() {
    assertEquals(TerrainVariant.DEFAULT.withMergeGap(64), TerrainVariant.decode("gap64 colour3"));
  }

  @Test
  void drawsInPiecesOnlyOnSoftwareUnlessChosen() {
    assertTrue(TerrainVariant.DEFAULT.piecesFor(true));
    assertFalse(TerrainVariant.DEFAULT.piecesFor(false));
    assertTrue(TerrainVariant.DEFAULT.withPieces(true).piecesFor(false));
  }

  @Test
  void neverDrawsFlatOnTheOldestCards() {
    assertFalse(TerrainVariant.DEFAULT.withFlat(true).flatFor(DrawTier.C));
    assertTrue(TerrainVariant.DEFAULT.withFlat(true).flatFor(DrawTier.B));
  }
}
