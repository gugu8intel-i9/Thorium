package dev.thorium.mesh;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class GreedyMergerTest {
  private static final int SIZE = 16;
  private static final int INTS = 5;

  @Test
  void joinsEqualFacesIntoOne() {
    long[] keys = new long[SIZE * SIZE];
    Arrays.fill(keys, 7L);
    assertArrayEquals(new int[] {0, 0, SIZE, SIZE, 0}, GreedyMerger.mergeJava(keys));
  }

  @Test
  void findsNothingInAnEmptySheet() {
    assertEquals(0, GreedyMerger.mergeJava(new long[SIZE * SIZE]).length);
  }

  @Test
  void keepsDifferentFacesApart() {
    long[] keys = new long[SIZE * SIZE];
    keys[0] = 1L;
    keys[1] = 2L;
    assertArrayEquals(new int[] {0, 0, 1, 1, 0, 1, 0, 1, 1, 1}, GreedyMerger.mergeJava(keys));
  }

  @Test
  void coversEveryFaceExactlyOnce() {
    long[] keys = new Random(3).longs(SIZE * SIZE, 0, 3).toArray();
    int[] faces = GreedyMerger.mergeJava(keys);
    long[] covered = new long[SIZE * SIZE];
    for (int at = 0; at < faces.length; at += INTS) {
      for (int cell = 0; cell < faces[at + 2] * faces[at + 3]; cell++) {
        int u = faces[at] + cell % faces[at + 2];
        int v = faces[at + 1] + cell / faces[at + 2];
        covered[u + v * SIZE] += keys[faces[at + 4]];
      }
    }
    assertArrayEquals(keys, covered);
  }
}
