package dev.thorium.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Deque;
import java.util.Random;
import org.junit.jupiter.api.Test;

class RangeAllocatorTest {
  private final RangeAllocator allocator = new RangeAllocator(100);

  @Test
  void usesTheSmallestGapThatFits() {
    this.allocator.allocate(50);
    this.allocator.allocate(10);
    this.allocator.allocate(20);
    this.allocator.free(0, 50);
    assertEquals(80, this.allocator.allocate(15));
  }

  @Test
  void saysNoWhenNothingFits() {
    assertEquals(-1, this.allocator.allocate(101));
    assertEquals(0, this.allocator.used());
  }

  @Test
  void refusesAnEmptyPiece() {
    assertThrows(IllegalArgumentException.class, () -> this.allocator.allocate(0));
  }

  @Test
  void joinsFreedNeighbours() {
    this.allocator.allocate(30);
    this.allocator.allocate(30);
    this.allocator.allocate(40);
    this.allocator.free(0, 30);
    this.allocator.free(60, 40);
    this.allocator.free(30, 30);
    assertEquals(0, this.allocator.allocate(100));
  }

  @Test
  void growingAddsRoomAtTheEnd() {
    this.allocator.allocate(90);
    this.allocator.grow(200);
    assertEquals(90, this.allocator.allocate(110));
    assertEquals(200, this.allocator.used());
  }

  @Test
  void neverHandsOutTheSamePlaceTwice() {
    Random random = new Random(1);
    BitSet taken = new BitSet();
    Deque<long[]> pieces = new ArrayDeque<>();
    for (int i = 0; i < 2000; i++) {
      long size = 1L + random.nextInt(12);
      long offset = random.nextInt(3) == 0 ? -1 : this.allocator.allocate(size);
      if (offset >= 0) {
        int from = (int) offset;
        int to = (int) (offset + size);
        assertEquals(0, taken.get(from, to).cardinality());
        taken.set(from, to);
        pieces.add(new long[] {offset, size});
      } else if (!pieces.isEmpty()) {
        long[] piece = pieces.remove();
        this.allocator.free(piece[0], piece[1]);
        taken.clear((int) piece[0], (int) (piece[0] + piece[1]));
      }
      assertEquals(taken.cardinality(), this.allocator.used());
    }
  }
}
