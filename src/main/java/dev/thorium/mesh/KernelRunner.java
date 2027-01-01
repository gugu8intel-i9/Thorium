package dev.thorium.mesh;

import dev.thorium.nativebridge.NativeCore;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;

/** Runs the Rust kernel, or the Java one without it, and sorts what comes out into a mesh. Used by one thread. */
final class KernelRunner {
   private static final int SOLID_LAYERS = 2;
   private static final int SIDES = 6;
   private static final int MATERIAL_MASK = 0xFFFFFF;
   private static final int FIRST_BOUND = 4096;
   private final MaterialRegistry materials;
   private final Long2IntOpenHashMap knownMaterials = new Long2IntOpenHashMap();
   private final MeshKernel fallback = new MeshKernel();
   private int[] out = new int[MeshOutput.bound(FIRST_BOUND)];
   private int[] palette = new int[FIRST_BOUND];

   KernelRunner(MaterialRegistry materials) {
      this.materials = materials;
      this.knownMaterials.defaultReturnValue(-1);
   }

   void run(MeshInput input, int quadBound, ThoriumMesh mesh) {
      int bound = MeshOutput.bound(quadBound);
      if (this.out.length < bound) {
         this.out = new int[Math.max(bound, this.out.length * 2)];
      }
      NativeCore core = NativeCore.get();
      if (core == null || core.meshBlocks(input, this.out, mesh.lod) < 0) {
         this.fallback.run(input, this.out);
      }
      this.readPalette();
      int at = MeshOutput.HEADER;
      for (int layer = 0; layer < SOLID_LAYERS; layer++) {
         at = this.readGrid(mesh, layer, at);
      }
      for (int layer = 0; layer < MeshOutput.FREES; layer++) {
         int size = this.out[MeshOutput.GRIDS + layer];
         mesh.free[layer] = Arrays.copyOfRange(this.out, at, at + size);
         at += size;
      }
      mesh.translucentCentroids = new float[this.out[MeshOutput.CENTROIDS]];
      for (int i = 0; i < mesh.translucentCentroids.length; i++) {
         mesh.translucentCentroids[i] = Float.intBitsToFloat(this.out[at + i]);
      }
      mesh.mergeInput = this.out[MeshOutput.MERGE_INPUT];
      mesh.mergeOutput = this.out[MeshOutput.MERGE_OUTPUT];
   }

   /** The kernel numbers the materials it meets from 0; this finds the number each has in the game. */
   private void readPalette() {
      int at = MeshOutput.HEADER + this.out[MeshOutput.CENTROIDS];
      for (int i = 0; i < MeshOutput.GRIDS + MeshOutput.FREES; i++) {
         at += this.out[i];
      }
      int count = this.out[MeshOutput.PALETTE];
      if (this.palette.length < count) {
         this.palette = new int[count * 2];
      }
      for (int i = 0; i < count; i++) {
         this.palette[i] = Math.max(this.material(this.out[at + i * 2], this.out[at + i * 2 + 1]), 0);
      }
   }

   private int material(int spriteId, int color) {
      long key = MaterialRegistry.key(spriteId, color);
      int id = this.knownMaterials.get(key);
      if (id < 0) {
         id = this.materials.id(key);
         if (id >= 0) {
            this.knownMaterials.put(key, id);
         }
      }
      return id;
   }

   private int readGrid(ThoriumMesh mesh, int layer, int start) {
      int total = 0;
      for (int dir = 0; dir < SIDES; dir++) {
         int size = this.out[layer * SIDES + dir];
         mesh.gridDirCounts[layer][dir] = size / ThoriumMesh.GRID_INTS;
         total += size;
      }
      for (int i = start + 1; i < start + total; i += ThoriumMesh.GRID_INTS) {
         this.out[i] = this.palette[this.out[i] & MATERIAL_MASK] | this.out[i] & ~MATERIAL_MASK;
      }
      int[] grid = new int[total];
      int from = 0;
      for (int dir = 0; dir < SIDES; dir++) {
         int size = this.out[layer * SIDES + dir];
         int[] quads = Arrays.copyOfRange(this.out, start + from, start + from + size);
         MeshBounds.sortByEighth(quads, grid, from, mesh.gridGroupCounts[layer], dir);
         from += size;
      }
      mesh.grid[layer] = grid;
      return start + total;
   }
}
