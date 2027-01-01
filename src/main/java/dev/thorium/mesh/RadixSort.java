package dev.thorium.mesh;

import dev.thorium.nativebridge.NativeCore;

/** Sorts numbers by size without comparing them, in Rust when it is there. */
public final class RadixSort {
  private static final int BYTES = 256;

  private RadixSort() {}

  /** The indices of the first {@code n} keys, largest first. */
  public static int[] sortDescending(float[] keys, int n) {
    NativeCore core = NativeCore.get();
    if (core != null && n > 0) {
      int[] out = new int[n];
      core.radixSortDescending(keys, n, out);
      return out;
    }

    return sortDescendingJava(keys, n);
  }

  /** The same in Java: sorts by one byte after the other, from the lowest. */
  public static int[] sortDescendingJava(float[] keys, int n) {
    int[] order = new int[n];
    int[] bits = new int[n];
    for (int i = 0; i < n; i++) {
      order[i] = i;
      bits[i] = ~Float.floatToRawIntBits(Math.max(keys[i], 0.0F));
    }
    for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
      order = sortByByte(order, bits, shift);
    }
    return order;
  }

  private static int[] sortByByte(int[] order, int[] bits, int shift) {
    int[] next = new int[BYTES + 1];
    for (int index : order) {
      next[((bits[index] >>> shift) & 0xFF) + 1]++;
    }
    for (int i = 0; i < BYTES; i++) {
      next[i + 1] += next[i];
    }
    int[] sorted = new int[order.length];
    for (int index : order) {
      int key = (bits[index] >>> shift) & 0xFF;
      sorted[next[key]] = index;
      next[key]++;
    }
    return sorted;
  }
}
