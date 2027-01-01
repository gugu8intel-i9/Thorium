package dev.thorium.mesh;

import java.util.Arrays;

/** Light and shading at the four corners of a block face. */
final class CornerLighting {
   static final int CORNERS = 4;
   private static final int FULL = 3;
   private static final int[] SIDE_U = {-1, 1, 1, -1};
   private static final int[] SIDE_V = {-1, -1, 1, 1};
   final int[] light = new int[CORNERS];
   final int[] ao = new int[CORNERS];

   void flat(int cellLight) {
      Arrays.fill(this.light, VoxelLighting.flatLight(cellLight & 0xFF));
      Arrays.fill(this.ao, FULL);
   }

   /** Blends the light of the cells around each corner of the face that looks into the cell at x, y, z. */
   void smooth(MeshInput in, int dir, int x, int y, int z) {
      int[] u = Dir.U[dir];
      int[] v = Dir.V[dir];
      for (int c = 0; c < CORNERS; c++) {
         int su = SIDE_U[c];
         int sv = SIDE_V[c];
         int s1 = cell(x + u[0] * su, y + u[1] * su, z + u[2] * su);
         int s2 = cell(x + v[0] * sv, y + v[1] * sv, z + v[2] * sv);
         int diagonal = cell(x + u[0] * su + v[0] * sv, y + u[1] * su + v[1] * sv, z + u[2] * su + v[2] * sv);
         this.blend(in, c, cell(x, y, z), new int[]{s1, s2, diagonal});
      }
   }

   private void blend(MeshInput in, int corner, int center, int[] around) {
      boolean[] solid = new boolean[around.length];
      boolean[] shades = new boolean[around.length];
      int[] lights = new int[around.length];
      for (int i = 0; i < around.length; i++) {
         solid[i] = (in.flags()[around[i]] & BlockStateTable.OPAQUE) != 0;
         shades[i] = (in.flags()[around[i]] & BlockStateTable.AO_OCCLUDER) != 0;
         lights[i] = in.light()[around[i]] & 0xFF;
      }
      this.ao[corner] = VoxelLighting.aoLevel(shades[0], shades[1], shades[2]);
      this.light[corner] = VoxelLighting.cornerLight(in.light()[center] & 0xFF, lights, solid);
   }

   void emit(int emission) {
      for (int c = 0; c < CORNERS; c++) {
         this.light[c] = VoxelLighting.withEmission(this.light[c], emission);
      }
   }

   boolean uniform() {
      for (int c = 1; c < CORNERS; c++) {
         if (this.light[c] != this.light[0] || this.ao[c] != this.ao[0]) {
            return false;
         }
      }
      return true;
   }

   boolean flipped() {
      return VoxelLighting.flipDiagonal(this.ao[0], this.ao[1], this.ao[2], this.ao[3]);
   }

   int packedAo() {
      return this.ao[0] | this.ao[1] << 2 | this.ao[2] << 4 | this.ao[3] << 6;
   }

   int lightBetween(float[] weights) {
      float block = 0.0F;
      float sky = 0.0F;
      for (int c = 0; c < CORNERS; c++) {
         block += weights[c] * (this.light[c] & 0xFF);
         sky += weights[c] * (this.light[c] >> 8);
      }
      return Math.round(block) | Math.round(sky) << 8;
   }

   float brightnessBetween(float[] weights) {
      float brightness = 0.0F;
      for (int c = 0; c < CORNERS; c++) {
         brightness += weights[c] * VoxelLighting.AO_BRIGHTNESS[this.ao[c]];
      }
      return brightness;
   }

   private static int cell(int x, int y, int z) {
      return Grid.index(inside(x), inside(y), inside(z));
   }

   private static int inside(int value) {
      return Math.clamp(value, 0, Grid.SIZE - 1);
   }
}
