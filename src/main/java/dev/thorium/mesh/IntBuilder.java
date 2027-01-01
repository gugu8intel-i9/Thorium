package dev.thorium.mesh;

import java.util.Arrays;

/** A list of ints that grows, and whose array can be used directly. */
final class IntBuilder {
  private static final int START = 1024;
  int[] data;
  int size;

  IntBuilder() {
    this.data = new int[START];
  }

  /** Starts full, with these. */
  IntBuilder(int... values) {
    this.data = values;
    this.size = values.length;
  }

  void add(int value) {
    if (this.size == this.data.length) {
      this.data = Arrays.copyOf(this.data, this.size * 2);
    }

    this.data[this.size] = value;
    this.size++;
  }

  void addAll(int[] values, int from, int count) {
    if (this.size + count > this.data.length) {
      this.data = Arrays.copyOf(this.data, Math.max(this.size + count, this.data.length * 2));
    }

    System.arraycopy(values, from, this.data, this.size, count);
    this.size += count;
  }

  void clear() {
    this.size = 0;
  }

  int[] toArray() {
    return Arrays.copyOf(this.data, this.size);
  }
}
