package dev.thorium.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class StillWorldTest {
  private static final long MS = 1_000_000L;

  @Test
  void drawsTheWorldTenTimesInOneSecondOnFastComputers() {
    assertEquals(100 * MS, StillWorld.rest(5 * MS, false));
  }

  @Test
  void restsLongerWhenTheWorldIsSlow() {
    assertEquals(600 * MS, StillWorld.rest(150 * MS, false));
  }

  @Test
  void neverRestsLongerThanOneSecond() {
    assertEquals(1000 * MS, StillWorld.rest(5000 * MS, false));
  }

  @Test
  void leavesMovingThingsAlone() {
    assertEquals(1000 * MS, StillWorld.rest(5 * MS, true));
  }
}
