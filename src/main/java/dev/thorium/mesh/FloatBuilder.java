package dev.thorium.mesh;

import java.util.Arrays;

/** A list of floats that grows, and whose array can be used directly. */
final class FloatBuilder {
  private static final int START = 256;
  float[] data = new float[START];
  int size;

  void add(float value) {
    if (this.size == this.data.length) {
      this.data = Arrays.copyOf(this.data, this.size * 2);
    }

    this.data[this.size] = value;
    this.size++;
  }

  void clear() {
    this.size = 0;
  }

  float[] toArray() {
    return Arrays.copyOf(this.data, this.size);
  }
}
