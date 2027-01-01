package dev.thorium.mesh;

import dev.thorium.nativebridge.NativeCore;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.concurrent.atomic.AtomicBoolean;

/** Joins equal faces that lie next to each other into bigger ones. */
public final class GreedyMerger {
  private static final int SIZE = 16;
  private static final int CELLS = SIZE * SIZE;
  private static final int RECTANGLE_INTS = 5;
  private final int[] rows = new int[SIZE];
  private final int[] nativeRects = new int[CELLS * RECTANGLE_INTS];
  private static final AtomicBoolean MERGE_FACES = new AtomicBoolean(true);

  /** Switches the joining on or off, for the tuner. */
  public static void setMergeFaces(boolean merge) {
    MERGE_FACES.set(merge);
    NativeCore core = NativeCore.get();
    if (core != null) {
      core.setMergeFaces(merge);
    }
  }

  /** Whether faces are joined at all. */
  public static boolean mergeFaces() {
    return MERGE_FACES.get();
  }

  void merge(long[] keys, Sink sink) {
    NativeCore core = NativeCore.get();
    if (core == null) {
      this.mergeInJava(keys, sink);
    } else {
      int n = core.greedyMerge(keys, this.nativeRects);

      for (int i = 0; i < n; i++) {
        int o = i * RECTANGLE_INTS;
        sink.quad(
            this.nativeRects[o],
            this.nativeRects[o + 1],
            this.nativeRects[o + 2],
            this.nativeRects[o + 3],
            keys[this.nativeRects[o + 4]]);
      }
    }
  }

  /** The Java version, for when the native core is missing and for checking it. */
  public static int[] mergeJava(long[] keys) {
    IntList out = new IntArrayList();
    new GreedyMerger()
        .mergeInJava(
            keys,
            (u, v, w, h, key) -> {
              out.add(u);
              out.add(v);
              out.add(w);
              out.add(h);
              out.add(u + v * SIZE);
            });
    return out.toIntArray();
  }

  private void mergeInJava(long[] keys, Sink sink) {
    if (!mergeFaces()) {
      for (int cell = 0; cell < CELLS; cell++) {
        if (keys[cell] != 0L) {
          sink.quad(cell % SIZE, cell / SIZE, 1, 1, keys[cell]);
        }
      }
      return;
    }
    this.fillRows(keys);
    for (int v = 0; v < SIZE; v++) {
      while (this.rows[v] != 0) {
        int u = Integer.numberOfTrailingZeros(this.rows[v]);
        int width = this.width(keys, u, v);
        int run = ((1 << width) - 1) << u;
        int height = 1;
        while (v + height < SIZE && this.rowMatches(keys, keys[u + v * SIZE], run, v + height)) {
          height++;
        }
        for (int h = 0; h < height; h++) {
          this.rows[v + h] &= ~run;
        }
        sink.quad(u, v, width, height, keys[u + v * SIZE]);
      }
    }
  }

  private void fillRows(long[] keys) {
    for (int v = 0; v < SIZE; v++) {
      int mask = 0;
      for (int u = 0; u < SIZE; u++) {
        if (keys[u + v * SIZE] != 0L) {
          mask |= 1 << u;
        }
      }
      this.rows[v] = mask;
    }
  }

  private int width(long[] keys, int u, int v) {
    int width = 1;
    while (u + width < SIZE
        && (this.rows[v] >>> (u + width) & 1) != 0
        && keys[u + width + v * SIZE] == keys[u + v * SIZE]) {
      width++;
    }
    return width;
  }

  private boolean rowMatches(long[] keys, long key, int run, int v) {
    if ((this.rows[v] & run) != run) {
      return false;
    }
    for (int left = run; left != 0; left &= left - 1) {
      if (keys[Integer.numberOfTrailingZeros(left) + v * SIZE] != key) {
        return false;
      }
    }
    return true;
  }

  interface Sink {
    void quad(int u, int v, int width, int height, long key);
  }
}
