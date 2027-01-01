package dev.thorium.mesh;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;

/** What the Java kernel has made so far, and how it is laid out for the mesher. The Rust kernel writes the same layout. */
final class MeshOutput {
   /** One list for each of the two solid layers and each side. */
   static final int GRIDS = 12;
   static final int FREES = 3;
   static final int CENTROIDS = 15;
   static final int PALETTE = 16;
   static final int MERGE_INPUT = 17;
   static final int MERGE_OUTPUT = 18;
   static final int LENGTH = 19;
   static final int HEADER = 20;
   private static final int INTS_PER_QUAD = 27;
   private static final int SPARE = 16;
   final IntBuilder[] grids = new IntBuilder[GRIDS];
   final IntBuilder[] frees = new IntBuilder[FREES];
   final FloatBuilder centroids = new FloatBuilder();
   private final Long2IntOpenHashMap palette = new Long2IntOpenHashMap();
   private final IntBuilder paletteOut = new IntBuilder();
   int mergeInput;
   int mergeOutput;

   MeshOutput() {
      Arrays.setAll(this.grids, i -> new IntBuilder());
      Arrays.setAll(this.frees, i -> new IntBuilder());
      this.palette.defaultReturnValue(-1);
   }

   static int bound(int quads) {
      return HEADER + quads * INTS_PER_QUAD + SPARE;
   }

   void clear() {
      for (IntBuilder grid : this.grids) {
         grid.clear();
      }
      for (IntBuilder free : this.frees) {
         free.clear();
      }
      this.centroids.clear();
      this.palette.clear();
      this.paletteOut.clear();
      this.mergeInput = 0;
      this.mergeOutput = 0;
   }

   int material(int spriteId, int color) {
      long key = MaterialRegistry.key(spriteId, color);
      int id = this.palette.get(key);
      if (id < 0) {
         id = this.palette.size();
         this.palette.put(key, id);
         this.paletteOut.add(spriteId);
         this.paletteOut.add(color & 0xFFFFFF);
      }
      return id;
   }

   /** Packs it all into {@code out} and returns how many ints that took. */
   int write(int[] out) {
      int at = HEADER;
      for (int i = 0; i < GRIDS; i++) {
         out[i] = this.grids[i].size;
         at = copy(this.grids[i], out, at);
      }
      for (int i = 0; i < FREES; i++) {
         out[GRIDS + i] = this.frees[i].size;
         at = copy(this.frees[i], out, at);
      }
      out[CENTROIDS] = this.centroids.size;
      for (int i = 0; i < this.centroids.size; i++) {
         out[at++] = Float.floatToRawIntBits(this.centroids.data[i]);
      }
      out[PALETTE] = this.paletteOut.size / 2;
      at = copy(this.paletteOut, out, at);
      out[MERGE_INPUT] = this.mergeInput;
      out[MERGE_OUTPUT] = this.mergeOutput;
      out[LENGTH] = at;
      return at;
   }

   private static int copy(IntBuilder from, int[] out, int at) {
      System.arraycopy(from.data, 0, out, at, from.size);
      return at + from.size;
   }
}
