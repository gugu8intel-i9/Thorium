package dev.thorium.mesh;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class QuadFormatTest {
  @Test
  void keepsEveryPartOfTheHeader() {
    int header =
        QuadFormat.gridHeader(QuadFormat.place(3, 14, 9), Dir.SOUTH, QuadFormat.size(16, 2), 0);
    assertEquals(3, QuadFormat.headerX(header));
    assertEquals(14, QuadFormat.headerY(header));
    assertEquals(9, QuadFormat.headerZ(header));
    assertEquals(Dir.SOUTH, QuadFormat.headerDir(header));
    assertEquals(16, QuadFormat.headerWidth(header));
    assertEquals(2, QuadFormat.headerHeight(header));
  }

  @Test
  void packsPositionsPreciselyEnough() {
    for (int pixel = -8; pixel < 264; pixel++) {
      float at = pixel / 16.0F;
      assertEquals(at, QuadFormat.decodePosition(QuadFormat.encodePosition(at)), 0.001F);
    }
  }
}
