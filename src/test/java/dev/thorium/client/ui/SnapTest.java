package dev.thorium.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SnapTest {
  @Test
  void pullsToTheMiddleOfTheScreen() {
    Snap snap = new Snap(77, 50);
    snap.screen(200);
    assertEquals(75, snap.place());
    assertEquals(100, snap.guide());
  }

  @Test
  void leavesItAloneWhenNothingIsNear() {
    Snap snap = new Snap(40, 50);
    snap.screen(200);
    assertEquals(40, snap.place());
    assertEquals(Snap.NONE, snap.guide());
  }

  @Test
  void putsItNextToAnotherItem() {
    Snap snap = new Snap(61, 20);
    snap.item(30, 60);
    assertEquals(62, snap.place());
  }

  @Test
  void choosesTheNearestLine() {
    Snap snap = new Snap(33, 20);
    snap.item(30, 90);
    snap.item(34, 90);
    assertEquals(34, snap.place());
  }
}
