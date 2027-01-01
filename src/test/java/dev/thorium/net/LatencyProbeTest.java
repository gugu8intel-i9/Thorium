package dev.thorium.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LatencyProbeTest {
  private final LatencyProbe probe = new LatencyProbe(new ChunkPacer());

  @Test
  void asksEveryQuarterSecond() {
    assertTrue(this.probe.shouldSend(1000L));
    assertFalse(this.probe.shouldSend(1249L));
    assertTrue(this.probe.shouldSend(1250L));
  }

  @Test
  void tellsWaitingFromDistance() {
    this.probe.onSample(0L, 50L);
    this.probe.onSample(250L, 130L);
    this.probe.onSample(500L, 170L);
    assertEquals(50L, this.probe.baseRtt());
    assertEquals(100.0, this.probe.recentQueueDelay());
  }

  @Test
  void forgetsOldAnswers() {
    this.probe.onSample(0L, 20L);
    this.probe.onSample(130_000L, 80L);
    assertEquals(80L, this.probe.baseRtt());
  }

  @Test
  void ignoresImpossibleAnswers() {
    this.probe.onSample(0L, -1L);
    this.probe.onSample(0L, 60_000L);
    assertEquals("No ping data yet (multiplayer only).", this.probe.summary());
  }

  @Test
  void startsOverForNewServers() {
    this.probe.onSample(0L, 20L);
    this.probe.reset();
    assertEquals(0.0, this.probe.recentQueueDelay());
  }
}
