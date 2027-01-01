package dev.thorium.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LoadedChunksTest {
  private final LoadedChunks chunks = new LoadedChunks();

  @Test
  void addsEachChunkOnce() {
    assertTrue(this.chunks.add(-3, 4));
    assertFalse(this.chunks.add(-3, 4));
    assertTrue(this.chunks.holds(-3, 4));
  }

  @Test
  void waitsForLightUntilItComes() {
    this.chunks.waitForLight(1, 2);
    assertFalse(this.chunks.holds(1, 2));
    assertTrue(this.chunks.lit(1, 2));
    assertFalse(this.chunks.lit(1, 2));
  }

  @Test
  void isNotOverdueRightAway() {
    this.chunks.waitForLight(1, 2);
    assertEquals(List.of(), this.chunks.overdue());
  }

  @Test
  void needsAllEightNeighbours() {
    for (int x = -1; x <= 1; x++) {
      for (int z = -1; z <= 1; z++) {
        this.chunks.add(x, z);
      }
    }
    assertTrue(this.chunks.withNeighbors(0, 0));
    this.chunks.remove(1, 1);
    assertFalse(this.chunks.withNeighbors(0, 0));
  }
}
