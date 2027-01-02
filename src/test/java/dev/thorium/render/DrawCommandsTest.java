package dev.thorium.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DrawCommandsTest {
  private final DrawCommands commands = new DrawCommands();

  private void draw(int gap, int kind, long... ranges) {
    this.commands.clear(gap);
    this.commands.begin(kind);
    for (int i = 0; i < ranges.length; i += 2) {
      this.commands.add(ranges[i], ranges[i + 1]);
    }
    this.commands.endSegment();
    this.commands.end();
  }

  @Test
  void joinsRangesNoFurtherApartThanTheGap() {
    this.draw(10, Kind.GRID_SOLID, 0, 5, 15, 20, 31, 40);
    assertEquals(2, this.commands.size());
    assertEquals(20 + 9, this.commands.quads()[Kind.GRID_SOLID]);
    assertEquals(3, this.commands.totalRanges());
  }

  @Test
  void joinsOverlappingRangesWithoutDrawingTwice() {
    this.draw(0, Kind.GRID_SOLID, 10, 30, 0, 20);
    assertEquals(30, this.commands.quads()[Kind.GRID_SOLID]);
  }

  @Test
  void keepsRangesApartBelowZero() {
    this.draw(-1, Kind.GRID_SOLID, 0, 5, 5, 10);
    assertEquals(2, this.commands.size());
  }

  @Test
  void splitsRangesTooLongForOneDraw() {
    this.draw(0, Kind.GRID_SOLID, 0, 70_000);
    assertEquals(2, this.commands.size());
    assertEquals(70_000, this.commands.quads()[Kind.GRID_SOLID]);
  }

  @Test
  void leavesOutEmptySegments() {
    this.commands.clear(0);
    this.commands.begin(Kind.GRID_CUTOUT);
    this.commands.endSegment();
    this.commands.add(0, 4);
    this.commands.endSegment();
    this.commands.end();
    assertEquals(1, this.commands.segments(Kind.GRID_CUTOUT));
    assertEquals(1, this.commands.segmentEnds()[0]);
  }

  @Test
  void startsFromNothingEachFrame() {
    this.draw(0, Kind.GRID_SOLID, 0, 5);
    this.commands.clear(0);
    assertEquals(0, this.commands.size());
    assertArrayEquals(new long[Kind.COUNT], this.commands.quads());
  }

  @Test
  void knowsWhetherDrawsAreTheSameAsBefore() {
    this.draw(0, Kind.GRID_SOLID, 0, 5);
    int[] before = this.commands.copy();
    this.draw(0, Kind.GRID_SOLID, 0, 5);
    assertTrue(this.commands.same(before));
    this.draw(0, Kind.GRID_SOLID, 0, 6);
    assertFalse(this.commands.same(before));
  }
}
