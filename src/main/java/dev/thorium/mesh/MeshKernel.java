package dev.thorium.mesh;

import static dev.thorium.mesh.CornerLighting.CORNERS;

import java.util.Arrays;

/** Turns blocks into quads. The Rust core does this much faster; this one is the fallback, and what Rust is checked against. */
public final class MeshKernel {
   private static final float EPS = 1.0E-4F;
   private static final int SLICE = 256;
   private static final int SIZE = 16;
   private static final int SIDES = 6;
   private static final int ALL_CORNERS = 0b01010101;
   private static final int AO_SHIFT = 16;
   private static final int TRANSFORM_SHIFT = 18;
   private static final int MATERIAL_SHIFT = 21;
   private static final int MATERIAL_MASK = 0xFFFFFF;
   private final MeshOutput output = new MeshOutput();
   private final CornerLighting corners = new CornerLighting();
   private final FluidKernel fluids = new FluidKernel(this.output);
   private final GreedyMerger merger = new GreedyMerger();
   private final long[][] keys = new long[MeshOutput.GRIDS][SIZE * SLICE];
   private final int[] touched = new int[MeshOutput.GRIDS];
   private final long[] sliceKeys = new long[SLICE];
   /** The quad being worked on: its corners along x, y and z, inside its block. */
   private final float[][] position = new float[3][CORNERS];
   private final int[] block = new int[3];

   /** Fills {@code out} and returns how many ints it used. */
   public int run(MeshInput in, int[] out) {
      this.output.clear();
      for (int c = 0; c < in.cellCount(); c++) {
         this.cell(in, c * MeshInput.CELL_INTS);
      }
      for (int f = 0; f < in.fluidCount(); f++) {
         this.fluids.add(in, f * MeshInput.FLUID_INTS);
      }
      for (int slot = 0; slot < MeshOutput.GRIDS; slot++) {
         this.mergeFaces(slot);
      }
      return this.output.write(out);
   }

   private void cell(MeshInput in, int cell) {
      int index = in.cells()[cell];
      this.block[0] = index % Grid.SIZE;
      this.block[1] = index / Grid.ROWS;
      this.block[2] = index / Grid.SIZE % Grid.SIZE;
      int visible = in.cells()[cell + MeshInput.CELL_VISIBLE];
      int first = in.cells()[cell + MeshInput.CELL_FIRST];
      int end = first + in.cells()[cell + MeshInput.CELL_COUNT];
      for (int quad = first; quad < end; quad++) {
         int cull = in.quads()[quad * MeshInput.QUAD_INTS];
         if (cull == MeshInput.NO_CULL || (visible >> cull & 1) != 0) {
            this.quad(in, cell, quad * MeshInput.QUAD_INTS);
         }
      }
   }

   private void quad(MeshInput in, int cell, int quad) {
      int[] quads = in.quads();
      int dir = quads[quad + MeshInput.QUAD_DIR];
      int flags = quads[quad + MeshInput.QUAD_FLAGS];
      boolean aligned = (flags & MeshInput.ALIGNED) != 0;
      boolean moved = this.place(in, cell, quad);
      int axis = Dir.axis(dir);
      float plane = Float.intBitsToFloat(quads[quad + MeshInput.QUAD_PLANE]) + Float.intBitsToFloat(in.cells()[cell + MeshInput.CELL_OFFSET + axis]);
      boolean onBoundary = aligned && Math.abs(plane - (Dir.positive(dir) ? 1.0F : 0.0F)) < EPS;
      this.light(in, quad, onBoundary);

      int layer = (in.cells()[cell + MeshInput.CELL_SOLID] & 1) != 0 ? ThoriumMesh.SOLID : quads[quad + MeshInput.QUAD_LAYER];
      int tint = (flags & MeshInput.TINTED) != 0 ? in.cells()[cell + MeshInput.CELL_TINTS + quads[quad + MeshInput.QUAD_TINT]] : -1;
      float shade = (flags & MeshInput.SHADED) != 0 ? in.shade()[dir] : 1.0F;
      if (onBoundary && !moved && layer != ThoriumMesh.TRANSLUCENT && quads[quad + MeshInput.QUAD_TRANSFORM] >= 0) {
         int material = this.output.material(quads[quad + MeshInput.QUAD_SPRITE], VoxelLighting.shadeColor(tint, shade));
         this.fullFace(layer * SIDES + dir, material, quads[quad + MeshInput.QUAD_TRANSFORM]);
      } else {
         this.freeFace(quads, quad, layer, new Paint(tint, shade));
      }
   }

   private record Paint(int tint, float shade) {
   }

   /** Reads the quad's corners; true if its block is nudged off the grid, like flowers are. */
   private boolean place(MeshInput in, int cell, int quad) {
      boolean moved = false;
      for (int axis = 0; axis < this.position.length; axis++) {
         float offset = Float.intBitsToFloat(in.cells()[cell + MeshInput.CELL_OFFSET + axis]);
         moved |= offset != 0.0F;
         for (int k = 0; k < CORNERS; k++) {
            this.position[axis][k] = Float.intBitsToFloat(in.quads()[quad + MeshInput.QUAD_POSITIONS + k * this.position.length + axis]) + offset;
         }
      }
      return moved;
   }

   private void light(MeshInput in, int quad, boolean onBoundary) {
      int dir = in.quads()[quad + MeshInput.QUAD_DIR];
      int flags = in.quads()[quad + MeshInput.QUAD_FLAGS];
      int x = this.block[0];
      int y = this.block[1];
      int z = this.block[2];
      if (onBoundary) {
         x += Dir.DX[dir];
         y += Dir.DY[dir];
         z += Dir.DZ[dir];
      }
      if ((flags & MeshInput.ALIGNED) != 0 && (flags & MeshInput.SMOOTH) != 0) {
         this.corners.smooth(in, dir, x, y, z);
      } else {
         this.corners.flat(in.light()[Grid.index(x, y, z)]);
      }
      int emission = in.quads()[quad + MeshInput.QUAD_EMISSION];
      if (emission > 0) {
         this.corners.emit(emission);
      }
   }

   private void fullFace(int slot, int material, int transform) {
      int dir = slot % SIDES;
      int x = this.block[0] - 1;
      int y = this.block[1] - 1;
      int z = this.block[2] - 1;
      if (this.corners.uniform()) {
         int slice = this.block[Dir.axis(dir)] - 1;
         int u = this.block[Dir.along(Dir.U[dir])] - 1;
         int v = this.block[Dir.along(Dir.V[dir])] - 1;
         this.keys[slot][slice * SLICE + u + v * SIZE] = Long.MIN_VALUE
            | (long)material << MATERIAL_SHIFT
            | (long)transform << TRANSFORM_SHIFT
            | (long)this.corners.ao[0] << AO_SHIFT
            | this.corners.light[0];
         this.touched[slot] |= 1 << slice;
         this.output.mergeInput++;
      } else {
         IntBuilder out = this.output.grids[slot];
         out.add(QuadFormat.gridHeader(x, y, z, dir, 1, 1, transform, this.corners.flipped()));
         out.add(material | this.corners.packedAo() << 24);
         out.add(this.corners.light[0] | this.corners.light[1] << 16);
         out.add(this.corners.light[2] | this.corners.light[3] << 16);
      }
   }

   private void freeFace(int[] quads, int quad, int layer, Paint paint) {
      int dir = quads[quad + MeshInput.QUAD_DIR];
      boolean aligned = (quads[quad + MeshInput.QUAD_FLAGS] & MeshInput.ALIGNED) != 0;
      IntBuilder out = this.output.frees[layer];
      float x = this.block[0] - 1;
      float y = this.block[1] - 1;
      float z = this.block[2] - 1;
      for (int k = 0; k < CORNERS; k++) {
         int light = this.corners.light[0];
         float brightness = 1.0F;
         if (aligned) {
            float[] weights = weights(this.position[Dir.along(Dir.U[dir])][k], this.position[Dir.along(Dir.V[dir])][k]);
            light = this.corners.lightBetween(weights);
            brightness = this.corners.brightnessBetween(weights);
         }
         float u = Float.intBitsToFloat(quads[quad + MeshInput.QUAD_UVS + k * 2]);
         float v = Float.intBitsToFloat(quads[quad + MeshInput.QUAD_UVS + k * 2 + 1]);
         out.add(QuadFormat.encodePosition(x + this.position[0][k]) | QuadFormat.encodePosition(y + this.position[1][k]) << 16);
         out.add(QuadFormat.encodePosition(z + this.position[2][k]) | light << 16);
         out.add(VoxelLighting.shadeColor(paint.tint, paint.shade * brightness));
         out.add(QuadFormat.encodeUnorm(u) | QuadFormat.encodeUnorm(v) << 16);
      }
      if (layer == ThoriumMesh.TRANSLUCENT) {
         this.output.centroids.add(x + middle(this.position[0]));
         this.output.centroids.add(y + middle(this.position[1]));
         this.output.centroids.add(z + middle(this.position[2]));
      }
   }

   /** How much each corner of the face counts at a point on it. */
   private static float[] weights(float atU, float atV) {
      float u = Math.clamp(atU, 0.0F, 1.0F);
      float v = Math.clamp(atV, 0.0F, 1.0F);
      return new float[]{(1.0F - u) * (1.0F - v), u * (1.0F - v), u * v, (1.0F - u) * v};
   }

   static float middle(float[] corners) {
      return (corners[0] + corners[1] + corners[2] + corners[3]) * 0.25F;
   }

   /** Joins equal faces that lie next to each other into bigger ones. */
   private void mergeFaces(int slot) {
      int dir = slot % SIDES;
      for (int left = this.touched[slot]; left != 0; left &= left - 1) {
         int slice = Integer.numberOfTrailingZeros(left);
         long[] all = this.keys[slot];
         System.arraycopy(all, slice * SLICE, this.sliceKeys, 0, SLICE);
         Arrays.fill(all, slice * SLICE, slice * SLICE + SLICE, 0L);
         this.merger.merge(this.sliceKeys, (u, v, width, height, key) -> {
            int[] at = new int[3];
            at[Dir.axis(dir)] = slice;
            at[Dir.along(Dir.U[dir])] = u;
            at[Dir.along(Dir.V[dir])] = v;
            int light = (int)(key & 0xFFFF);
            int ao = (int)(key >>> AO_SHIFT & 3) * ALL_CORNERS;
            int transform = (int)(key >>> TRANSFORM_SHIFT & 7);
            int material = (int)(key >>> MATERIAL_SHIFT) & MATERIAL_MASK;
            IntBuilder out = this.output.grids[slot];
            out.add(QuadFormat.gridHeader(at[0], at[1], at[2], dir, width, height, transform, false));
            out.add(material | ao << 24);
            out.add(light | light << 16);
            out.add(light | light << 16);
            this.output.mergeOutput++;
         });
      }
      this.touched[slot] = 0;
   }
}
