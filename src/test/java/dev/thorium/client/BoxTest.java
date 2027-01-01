package dev.thorium.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BoxTest {
  private static final Box BOX = new Box(10, 20, 30, 40);

  @Test
  void holdsItsFirstPixelButNotTheOneAfterItsLast() {
    assertTrue(BOX.has(10, 20));
    assertFalse(BOX.has(40, 20));
    assertFalse(BOX.has(10, 60));
  }

  @Test
  void growsOnEverySide() {
    assertEquals(new Box(8, 18, 34, 44), BOX.grow(2));
    assertEquals(new Box(9, 17, 32, 46), BOX.grow(1, 3));
  }

  @Test
  void holdsOnlyWhatIsWhollyInside() {
    assertTrue(BOX.holds(BOX));
    assertTrue(BOX.holds(BOX.grow(-1)));
    assertFalse(BOX.holds(BOX.move(1, 0)));
  }
}
