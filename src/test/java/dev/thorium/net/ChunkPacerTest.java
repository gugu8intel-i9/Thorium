package dev.thorium.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ChunkPacerTest {
  private static final float VANILLA = 9.0F;
  private final ChunkPacer pacer = new ChunkPacer();

  /** What it asks for per tick after a number of windows, each with four chunks arriving. */
  private double rateAfter(int windows, double queueDelayMs) {
    this.pacer.setEnabled(true);
    for (int i = 1; i <= windows; i++) {
      this.pacer.onWindow(
          new ChunkPacer.Totals(i * ChunkPacer.WINDOW_MS, i * 40_000L, i * 4L), queueDelayMs);
    }
    double sum = 0.0;
    for (int i = 0; i < 100; i++) {
      sum += this.pacer.apply(VANILLA);
    }
    return sum / 100.0;
  }

  @Test
  void leavesMinecraftAloneWhenOff() {
    assertEquals(VANILLA, this.pacer.apply(VANILLA));
  }

  @Test
  void asksForMoreWhileNothingWaits() {
    assertTrue(this.rateAfter(20, 0.0) > 10.0);
  }

  @Test
  void slowsDownWhenDataPilesUp() {
    assertTrue(this.rateAfter(20, 400.0) < 0.4);
  }

  @Test
  void startsOverForNewServers() {
    this.rateAfter(20, 400.0);
    this.pacer.reset();
    assertEquals(2.0, this.pacer.apply(VANILLA), 0.01);
  }
}
