package dev.thorium.render;

import dev.thorium.config.ThoriumConfig;
import dev.thorium.cull.HiZ;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

/**
 * Finds out whether leaving out what is hidden behind terrain pays, and which way of finding it is
 * fastest. Goes round twice: the game speeds up as it warms up, which would favour the last.
 */
final class OcclusionTrial {
  private static final int ROUNDS = 2;
  private static final int CARD = 0;
  private static final int PROCESSOR = 1;
  private static final int OFF = 2;
  private static final double CLEARLY_FASTER = 0.97;
  private static final String[] NAMES = {
    "depth from the graphics card", "depth drawn on the processor", "off"
  };
  private final double[] best = new double[NAMES.length];
  private int step;

  OcclusionTrial() {
    Arrays.fill(this.best, Double.MAX_VALUE);
    set(CARD);
  }

  private static void set(int way) {
    ThoriumConfig config = ThoriumConfig.get();
    config.occlusionPays = way != OFF;
    config.rasterOcclusion = way == PROCESSOR;
    HiZ.INSTANCE.reset();
  }

  /** Back to the safe default, when it can't be finished. */
  static void abandon() {
    set(CARD);
  }

  /** Takes the time of the way now in use; returns whether that was the last. */
  boolean report(double ms) {
    int way = this.step % NAMES.length;
    this.best[way] = Math.min(this.best[way], ms);
    this.step++;
    if (this.step < ROUNDS * NAMES.length) {
      set(this.step % NAMES.length);
      return false;
    }
    int on = this.best[PROCESSOR] < this.best[CARD] * CLEARLY_FASTER ? PROCESSOR : CARD;
    // Off only when clearly faster: hiding also spares mobs and block entities behind hills.
    set(this.best[OFF] < this.best[on] * CLEARLY_FASTER ? OFF : on);
    return true;
  }

  List<String> table() {
    return IntStream.range(0, NAMES.length)
        .mapToObj(way ->
            String.format(
                Locale.ROOT,
                "  %6.2f ms  hiding things behind terrain: %s (frame time)",
                this.best[way],
                NAMES[way]))
        .toList();
  }
}
