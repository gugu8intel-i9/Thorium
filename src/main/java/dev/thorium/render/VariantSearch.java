package dev.thorium.render;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/** Finds the fastest {@link TerrainVariant} by trying one setting after the other. */
final class VariantSearch {
  /** How much of the best time a setting may take to replace it. */
  private static final double MOST = 0.97;

  private static final int PAIR = 4;
  private static final int SMALL_GAP = 256;
  private static final int BIG_GAP = 4096;
  private final boolean inPairs;
  private final Deque<Function<TerrainVariant, List<TerrainVariant>>> settings;
  private final Deque<TerrainVariant> queue = new ArrayDeque<>();
  private final List<String> rows = new ArrayList<>();
  private final double[] pair = new double[PAIR];
  private int step;
  private TerrainVariant best;
  private double bestMs = Double.MAX_VALUE;
  private @Nullable TerrainVariant rival;
  private @Nullable TerrainVariant current;

  VariantSearch(TerrainVariant start, boolean plainVertices) {
    this.inPairs = plainVertices;
    this.settings = plainVertices ? plainVertexSettings() : indirectSettings();
    this.best = start;
    this.current = start;
  }

  private static Deque<Function<TerrainVariant, List<TerrainVariant>>> plainVertexSettings() {
    // Merging faces changes every chunk: trying it would reload the world in the middle of play,
    // and it always won.
    return new ArrayDeque<>(
        List.of(
            VariantSearch::regions,
            VariantSearch::samplings,
            best -> List.of(best.withPieces(false), best.withPieces(true))));
  }

  private static Deque<Function<TerrainVariant, List<TerrainVariant>>> indirectSettings() {
    return new ArrayDeque<>(
        List.of(
            best -> List.of(best.withFlat(true), best.withFlat(false)),
            VariantSearch::gaps,
            VariantSearch::regions,
            VariantSearch::samplings,
            best -> List.of(best.withDummyAttribute(false), best.withDummyAttribute(true)),
            best -> List.of(best.withMerge(!best.mergesFaces()))));
  }

  private static List<TerrainVariant> gaps(TerrainVariant best) {
    return best.flat() == 1
        ? List.of()
        : List.of(
            best.withMergeGap(SMALL_GAP),
            best.withMergeGap(BIG_GAP),
            best.withMergeGap(0),
            best.withMergeGap(-1));
  }

  private static List<TerrainVariant> regions(TerrainVariant best) {
    return List.of(best.withRegions(false), best.withRegions(true));
  }

  private static List<TerrainVariant> samplings(TerrainVariant best) {
    return List.of(
        best.withSampling(TerrainVariant.NORMAL_SAMPLING),
        best.withSampling(TerrainVariant.NO_ANISOTROPY),
        best.withSampling(TerrainVariant.SIMPLE_MIP),
        best.withSampling(TerrainVariant.NEAREST_MIP));
  }

  /** The one to measure next, or null when done. */
  @Nullable TerrainVariant current() {
    return this.current;
  }

  TerrainVariant best() {
    return this.best;
  }

  /**
   * Whole-frame times drift while the game warms up, so each setting takes turns with the best one
   * so far: best, new, best, new. It wins only if it was faster both times.
   */
  boolean inPairs() {
    return this.inPairs;
  }

  /** Takes the time {@link #current} was measured at, and moves on to the next. */
  void report(double ms) {
    if (this.rival != null) {
      this.reportPair(this.rival, ms);
      return;
    }
    this.rows.add(row(ms, this.current));
    if (ms < this.bestMs * MOST) {
      this.best = this.current;
      this.bestMs = ms;
    }
    this.advance();
  }

  private void reportPair(TerrainVariant tried, double ms) {
    this.pair[this.step] = ms;
    this.step++;
    if (this.step < PAIR) {
      this.current = this.step % 2 == 0 ? this.best : tried;
      return;
    }
    this.step = 0;
    double before = this.pair[0] + this.pair[2];
    double after = this.pair[1] + this.pair[3];
    this.rows.add(
        row(after / 2.0, tried) + String.format(Locale.ROOT, " (was %.2f)", before / 2.0));
    if (after < before * MOST && this.pair[1] < this.pair[0] && this.pair[3] < this.pair[2]) {
      this.best = tried;
    }
    this.advance();
  }

  private static String row(double ms, TerrainVariant variant) {
    return String.format(Locale.ROOT, "  %6.2f ms  %s", ms, variant.describe());
  }

  private void advance() {
    while (this.queue.isEmpty() && !this.settings.isEmpty()) {
      this.queue.addAll(this.settings.remove().apply(this.best));
      this.queue.remove(this.best);
    }
    TerrainVariant next = this.queue.poll();
    this.rival = this.inPairs ? next : null;
    this.current = this.inPairs && next != null ? this.best : next;
  }

  List<String> table() {
    List<String> table = new ArrayList<>();
    table.add("Thorium tune (median time per setting):");
    table.addAll(this.rows);
    return table;
  }
}
