package dev.thorium.world;

import dev.thorium.mesh.ThoriumMesh;
import java.util.concurrent.atomic.LongAdder;

/** Totals of the chunk builders since the world was opened. */
public final class BuildStats {
  private final LongAdder built = new LongAdder();
  private final LongAdder early = new LongAdder();
  private final LongAdder nanos = new LongAdder();
  private final LongAdder quads = new LongAdder();
  private final LongAdder mergeInput = new LongAdder();
  private final LongAdder mergeOutput = new LongAdder();

  void addEarly() {
    this.early.increment();
  }

  void add(ThoriumMesh mesh, long buildNanos) {
    this.built.increment();
    this.nanos.add(buildNanos);
    for (int layer = 0; layer < mesh.grid.length; layer++) {
      this.quads.add(mesh.gridQuads(layer));
    }
    for (int layer = 0; layer < mesh.free.length; layer++) {
      this.quads.add(mesh.freeQuads(layer));
    }
    this.mergeInput.add(mesh.mergeInput);
    this.mergeOutput.add(mesh.mergeOutput);
  }

  /** How many sections were built. */
  public long built() {
    return this.built.sum();
  }

  /** How many of them before all their neighbours had arrived. */
  public long builtEarly() {
    return this.early.sum();
  }

  /** The time it all took. */
  public long nanos() {
    return this.nanos.sum();
  }

  /** How many faces came out. */
  public long quads() {
    return this.quads.sum();
  }

  /** How many faces went into the joining. */
  public long mergeInput() {
    return this.mergeInput.sum();
  }

  /** How many of those were left after it. */
  public long mergeOutput() {
    return this.mergeOutput.sum();
  }
}
