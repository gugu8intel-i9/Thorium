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

   public long built() {
      return this.built.sum();
   }

   public long builtEarly() {
      return this.early.sum();
   }

   public long nanos() {
      return this.nanos.sum();
   }

   public long quads() {
      return this.quads.sum();
   }

   public long mergeInput() {
      return this.mergeInput.sum();
   }

   public long mergeOutput() {
      return this.mergeOutput.sum();
   }
}
