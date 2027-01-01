package dev.thorium.mesh;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class RadixSortTest {
  @Test
  void putsTheLargestFirst() {
    assertArrayEquals(
        new int[] {1, 2, 0}, RadixSort.sortDescendingJava(new float[] {0.5F, 900.0F, 3.0F}, 3));
  }

  @Test
  void keepsTheOrderOfEqualKeys() {
    assertArrayEquals(
        new int[] {0, 1, 2}, RadixSort.sortDescendingJava(new float[] {2.0F, 2.0F, 2.0F}, 3));
  }

  @Test
  void looksAtTheFirstKeysOnly() {
    assertEquals(1, RadixSort.sortDescendingJava(new float[] {1.0F, 2.0F}, 1).length);
  }

  @Test
  void sortsManyKeys() {
    Random random = new Random(5);
    float[] keys = new float[5000];
    for (int i = 0; i < keys.length; i++) {
      keys[i] = random.nextFloat() * 1.0E6F;
    }
    int[] order = RadixSort.sortDescendingJava(keys, keys.length);
    for (int i = 1; i < order.length; i++) {
      assertTrue(keys[order[i - 1]] >= keys[order[i]]);
    }
  }
}
