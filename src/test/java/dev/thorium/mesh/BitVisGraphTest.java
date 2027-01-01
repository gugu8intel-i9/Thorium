package dev.thorium.mesh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class BitVisGraphTest {
  private static final int FULL_ROW = 0xFFFF;
  private final int[] open = new int[BitVisGraph.ROWS];

  @Test
  void solidRockHidesEverything() {
    assertEquals(0L, BitVisGraph.computeJava(this.open));
  }

  @Test
  void airShowsEverySide() {
    Arrays.fill(this.open, FULL_ROW);
    assertEquals(BitVisGraph.ALL_CONNECTED, BitVisGraph.computeJava(this.open));
  }

  @Test
  void tunnelsJoinOnlyTheirTwoEnds() {
    this.open[5 * BitVisGraph.SIZE + 5] = FULL_ROW;
    long graph = BitVisGraph.computeJava(this.open);
    assertTrue(BitVisGraph.connected(graph, Dir.WEST, Dir.EAST));
    assertTrue(BitVisGraph.connected(graph, Dir.EAST, Dir.WEST));
    assertFalse(BitVisGraph.connected(graph, Dir.WEST, Dir.UP));
    assertFalse(BitVisGraph.connected(graph, Dir.DOWN, Dir.UP));
  }

  @Test
  void separateHolesDoNotSeeEachOther() {
    this.open[5 * BitVisGraph.SIZE + 5] = 0x8001;
    assertFalse(BitVisGraph.connected(BitVisGraph.computeJava(this.open), Dir.WEST, Dir.EAST));
  }

  @Test
  void closedCavesAreInvisible() {
    this.open[5 * BitVisGraph.SIZE + 5] = 0x0FF0;
    assertEquals(0L, BitVisGraph.computeJava(this.open));
  }
}
