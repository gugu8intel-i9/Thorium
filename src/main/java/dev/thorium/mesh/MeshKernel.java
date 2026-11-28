package dev.thorium.mesh;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;

public final class MeshKernel {
   public static final int CELL_INTS = 16;
   public static final int QUAD_INTS = 32;
   public static final int HEADER = 20;
   public static final int CELL_FORCE_OPAQUE = 1;
   public static final int QUAD_ALIGNED = 1;
   public static final int QUAD_AO = 2;
   public static final int QUAD_SHADE = 4;
   public static final int QUAD_TINTED = 8;
   public static final int NO_CULL = 6;
   public static final int FLUID_INTS = 24;
   private static final float SIDE_INSET = 0.001F;
   private static final float EPS = 1.0E-4F;
   private final IntBuilder[] grid = new IntBuilder[12];
   private final IntBuilder[] free = new IntBuilder[3];
   private final FloatBuilder centroids = new FloatBuilder();
   private final long[][] keys = new long[12][4096];
   private final int[] touched = new int[12];
   private final long[] sliceKeys = new long[256];
   private final GreedyMerger merger = new GreedyMerger();
   private final Long2IntOpenHashMap palette = new Long2IntOpenHashMap();
   private final IntBuilder paletteOut = new IntBuilder();
   private final int[] cornerLight = new int[4];
   private final int[] cornerAo = new int[4];
   private final float[] vx = new float[4];
   private final float[] vy = new float[4];
   private final float[] vz = new float[4];
   private int mergeInput;
   private int mergeOutput;
   private static final int[] NO_FLUIDS = new int[0];
   private static final int[] NO_GROUPS = new int[5832];
   private static final float[] NO_HEIGHTS = new float[5832];

   public static int outputBound(int quads) {
      return 20 + quads * 27 + 16;
   }

   public MeshKernel() {
      for (int i = 0; i < 12; i++) {
         this.grid[i] = new IntBuilder();
      }

      for (int i = 0; i < 3; i++) {
         this.free[i] = new IntBuilder();
      }

      this.palette.defaultReturnValue(-1);
   }

   public int run(int[] cells, int cellCount, int[] quads, int[] flags, byte[] light, float[] shade, int[] out) {
      return this.run(cells, cellCount, quads, flags, light, shade, NO_FLUIDS, 0, NO_GROUPS, NO_HEIGHTS, out);
   }

   public int run(
      int[] cells,
      int cellCount,
      int[] quads,
      int[] flags,
      byte[] light,
      float[] shade,
      int[] fluids,
      int fluidCount,
      int[] fluidGroup,
      float[] fluidHeight,
      int[] out
   ) {
      for (int i = 0; i < 12; i++) {
         this.grid[i].clear();
      }

      for (int i = 0; i < 3; i++) {
         this.free[i].clear();
      }

      this.centroids.clear();
      this.palette.clear();
      this.paletteOut.clear();
      this.mergeInput = 0;
      this.mergeOutput = 0;

      for (int c = 0; c < cellCount; c++) {
         int co = c * 16;
         int index = cells[co];
         int px = index % 18;
         int pz = index / 18 % 18;
         int py = index / 324;
         int visible = cells[co + 1];
         int first = cells[co + 2];
         int count = cells[co + 3];

         for (int q = first; q < first + count; q++) {
            int cull = quads[q * 32];
            if (cull == 6 || (visible >> cull & 1) != 0) {
               this.emitQuad(cells, co, quads, q * 32, flags, light, shade, px, py, pz);
            }
         }
      }

      for (int f = 0; f < fluidCount; f++) {
         this.fluid(fluids, f * 24, flags, light, shade, fluidGroup, fluidHeight);
      }

      this.flushGreedy();
      return this.write(out);
   }

   private static float cellHeight(int[] flags, int[] group, float[] height, int fluid, int px, int py, int pz) {
      if (px >= 0 && pz >= 0 && px < 18 && pz < 18) {
         int i = Grid.index(px, py, pz);
         if (group[i] == fluid) {
            return py + 1 < 18 && group[Grid.index(px, py + 1, pz)] == fluid ? 1.0F : height[i];
         } else {
            return (flags[i] & 2) != 0 ? Float.NaN : 0.0F;
         }
      } else {
         return Float.NaN;
      }
   }

   private static float cornerHeight(int[] flags, int[] group, float[] height, int fluid, int px, int py, int pz, int dx, int dz, float own) {
      float sum = 0.0F;
      int count = 0;

      for (int a = 0; a < 2; a++) {
         for (int b = 0; b < 2; b++) {
            int x = px + (a == 0 ? 0 : dx);
            int z = pz + (b == 0 ? 0 : dz);
            float h = cellHeight(flags, group, height, fluid, x, py, z);
            if (h >= 1.0F) {
               return 1.0F;
            }

            if (!Float.isNaN(h)) {
               float weight = h >= 0.8F ? 10.0F : 1.0F;
               sum += h * weight;
               count += (int)weight;
            }
         }
      }

      return count == 0 ? own : sum / count;
   }

   private void fluid(int[] r, int o, int[] flags, byte[] light, float[] shade, int[] group, float[] height) {
      int index = r[o];
      int px = index % 18;
      int pz = index / 18 % 18;
      int py = index / 324;
      int layer = r[o + 1];
      int tint = r[o + 2];
      int fluid = r[o + 3];
      float own = Float.intBitsToFloat(r[o + 4]);
      boolean doubleSided = layer == 2;
      IntBuilder out = this.free[layer];
      int ownLight = light[index] & 255;
      int aboveLight = light[Grid.index(px, py + 1, pz)] & 255;
      int lit = VoxelLighting.flatLight(Math.max(ownLight & 15, aboveLight & 15) | Math.max(ownLight >> 4, aboveLight >> 4) << 4);
      boolean fluidAbove = group[Grid.index(px, py + 1, pz)] == fluid;
      float h00 = fluidAbove ? 1.0F : cornerHeight(flags, group, height, fluid, px, py, pz, -1, -1, own);
      float h10 = fluidAbove ? 1.0F : cornerHeight(flags, group, height, fluid, px, py, pz, 1, -1, own);
      float h11 = fluidAbove ? 1.0F : cornerHeight(flags, group, height, fluid, px, py, pz, 1, 1, own);
      float h01 = fluidAbove ? 1.0F : cornerHeight(flags, group, height, fluid, px, py, pz, -1, 1, own);
      float x = px - 1;
      float y = py - 1;
      float z = pz - 1;
      float su0 = Float.intBitsToFloat(r[o + 5]);
      float sv0 = Float.intBitsToFloat(r[o + 6]);
      float su1 = Float.intBitsToFloat(r[o + 7]);
      float sv1 = Float.intBitsToFloat(r[o + 8]);
      float fu0 = Float.intBitsToFloat(r[o + 9]);
      float fv0 = Float.intBitsToFloat(r[o + 10]);
      float fu1 = Float.intBitsToFloat(r[o + 11]);
      float fv1 = Float.intBitsToFloat(r[o + 12]);
      if (r[o + 21] != 0) {
         int color = sided(VoxelLighting.shadeColor(tint, shade[1]), doubleSided);
         float[] cx = new float[]{0.0F, 0.0F, 1.0F, 1.0F};
         float[] cz = new float[]{0.0F, 1.0F, 1.0F, 0.0F};
         float[] ch = new float[]{h00, h01, h11, h10};
         float[] cu = new float[4];
         float[] cv = new float[4];

         for (int k = 0; k < 4; k++) {
            cu[k] = Float.intBitsToFloat(r[o + 13 + k * 2]);
            cv[k] = Float.intBitsToFloat(r[o + 14 + k * 2]);
         }

         this.fluidQuad(out, x, y, z, cx, ch, cz, cu, cv, lit, color, layer);
      }

      int below = Grid.index(px, py - 1, pz);
      if (group[below] != fluid && (flags[below] & 2) == 0) {
         int color = sided(VoxelLighting.shadeColor(tint, shade[0]), doubleSided);
         float[] cx = new float[]{0.0F, 1.0F, 1.0F, 0.0F};
         float[] cy = new float[]{0.001F, 0.001F, 0.001F, 0.001F};
         float[] cz = new float[]{0.0F, 0.0F, 1.0F, 1.0F};
         float[] cu = new float[]{su0, su1, su1, su0};
         float[] cv = new float[]{sv0, sv0, sv1, sv1};
         this.fluidQuad(out, x, y, z, cx, cy, cz, cu, cv, lit, color, layer);
      }

      float[][] sides = new float[][]{
         {0.0F, 0.0F, 1.0F, 0.0F, h00, h10}, {1.0F, 1.0F, 0.0F, 1.0F, h11, h01}, {0.0F, 1.0F, 0.0F, 0.0F, h01, h00}, {1.0F, 0.0F, 1.0F, 1.0F, h10, h11}
      };
      int[] dirs = new int[]{2, 3, 4, 5};

      for (int side = 0; side < 4; side++) {
         int d = dirs[side];
         int n = Grid.index(px + Dir.DX[d], py, pz + Dir.DZ[d]);
         if (group[n] != fluid && (flags[n] & 2) == 0) {
            float[] f = sides[side];
            float ha = f[4];
            float hb = f[5];
            int color = sided(VoxelLighting.shadeColor(tint, shade[d]), doubleSided);
            float[] cx = new float[]{f[0], f[2], f[2], f[0]};
            float[] cz = new float[]{f[1], f[3], f[3], f[1]};
            float[] cy = new float[]{ha, hb, 0.0F, 0.0F};
            float du = fu1 - fu0;
            float dv = fv1 - fv0;
            float[] cu = new float[]{fu0 + du * 0.0F, fu0 + du * 0.5F, fu0 + du * 0.5F, fu0 + du * 0.0F};
            float[] cv = new float[]{fv0 + dv * ((1.0F - ha) * 0.5F), fv0 + dv * ((1.0F - hb) * 0.5F), fv0 + dv * 0.5F, fv0 + dv * 0.5F};
            this.fluidQuad(out, x, y, z, cx, cy, cz, cu, cv, lit, color, layer);
         }
      }
   }

   static int sided(int color, boolean doubleSided) {
      return doubleSided ? color & 16777215 | -33554432 : color;
   }

   private void fluidQuad(
      IntBuilder out, float x, float y, float z, float[] cx, float[] cy, float[] cz, float[] cu, float[] cv, int light, int color, int layer
   ) {
      float sumX = 0.0F;
      float sumY = 0.0F;
      float sumZ = 0.0F;

      for (int k = 0; k < 4; k++) {
         out.add(QuadFormat.encodePosition(x + cx[k]) | QuadFormat.encodePosition(y + cy[k]) << 16);
         out.add(QuadFormat.encodePosition(z + cz[k]) | light << 16);
         out.add(color);
         out.add(QuadFormat.encodeUnorm(cu[k]) | QuadFormat.encodeUnorm(cv[k]) << 16);
         sumX += cx[k];
         sumY += cy[k];
         sumZ += cz[k];
      }

      if (layer == 2) {
         this.centroids.add(x + sumX * 0.25F);
         this.centroids.add(y + sumY * 0.25F);
         this.centroids.add(z + sumZ * 0.25F);
      }
   }

   private void emitQuad(int[] cells, int co, int[] quads, int qo, int[] flags, byte[] light, float[] shade, int px, int py, int pz) {
      int dir = quads[qo + 1];
      int layer = (cells[co + 4] & 1) != 0 ? 0 : quads[qo + 2];
      int qf = quads[qo + 3];
      int axis = Dir.axis(dir);
      float ofx = Float.intBitsToFloat(cells[co + 5]);
      float ofy = Float.intBitsToFloat(cells[co + 6]);
      float ofz = Float.intBitsToFloat(cells[co + 7]);

      for (int k = 0; k < 4; k++) {
         this.vx[k] = Float.intBitsToFloat(quads[qo + 9 + k * 3]) + ofx;
         this.vy[k] = Float.intBitsToFloat(quads[qo + 10 + k * 3]) + ofy;
         this.vz[k] = Float.intBitsToFloat(quads[qo + 11 + k * 3]) + ofz;
      }

      boolean aligned = (qf & 1) != 0;
      float plane = Float.intBitsToFloat(quads[qo + 8]) + (axis == 0 ? ofx : (axis == 1 ? ofy : ofz));
      float boundary = Dir.positive(dir) ? 1.0F : 0.0F;
      boolean onBoundary = aligned && Math.abs(plane - boundary) < 1.0E-4F;
      int tint = (qf & 8) != 0 ? cells[co + 8 + quads[qo + 4]] : -1;
      float faceShade = (qf & 4) != 0 ? shade[dir] : 1.0F;
      int emission = quads[qo + 7];
      int cx = px;
      int cy = py;
      int cz = pz;
      if (onBoundary) {
         cx = px + Dir.DX[dir];
         cy = py + Dir.DY[dir];
         cz = pz + Dir.DZ[dir];
      }

      if (aligned) {
         this.cornerLighting(flags, light, dir, cx, cy, cz, (qf & 2) != 0);
      } else {
         int flat = VoxelLighting.flatLight(light[Grid.index(px, py, pz)] & 255);
         Arrays.fill(this.cornerLight, flat);
         Arrays.fill(this.cornerAo, 3);
      }

      if (emission > 0) {
         for (int c = 0; c < 4; c++) {
            this.cornerLight[c] = VoxelLighting.withEmission(this.cornerLight[c], emission);
         }
      }

      int transform = quads[qo + 6];
      if (onBoundary && layer != 2 && ofx == 0.0F && ofy == 0.0F && ofz == 0.0F && transform >= 0) {
         this.grid(dir, layer, px, py, pz, transform, quads[qo + 5], VoxelLighting.shadeColor(tint, faceShade));
      } else {
         this.emitFree(quads, qo, dir, layer, px, py, pz, tint, faceShade, aligned);
      }
   }

   private int material(int spriteId, int color) {
      long key = MaterialRegistry.key(spriteId, color);
      int id = this.palette.get(key);
      if (id < 0) {
         id = this.palette.size();
         this.palette.put(key, id);
         this.paletteOut.add(spriteId);
         this.paletteOut.add(color & 16777215);
      }

      return id;
   }

   private void grid(int dir, int layer, int px, int py, int pz, int transform, int spriteId, int color) {
      int ua = Dir.U[dir][0] != 0 ? 0 : (Dir.U[dir][1] != 0 ? 1 : 2);
      int va = Dir.V[dir][0] != 0 ? 0 : (Dir.V[dir][1] != 0 ? 1 : 2);
      int bx = px - 1;
      int by = py - 1;
      int bz = pz - 1;
      int light0 = this.cornerLight[0];
      int ao0 = this.cornerAo[0];
      boolean uniform = true;

      for (int c = 1; c < 4; c++) {
         if (this.cornerLight[c] != light0 || this.cornerAo[c] != ao0) {
            uniform = false;
            break;
         }
      }

      int material = this.material(spriteId, color);
      int slot = layer * 6 + dir;
      if (uniform) {
         long key = Long.MIN_VALUE | (long)material << 21 | (long)transform << 18 | (long)ao0 << 16 | light0;
         int axis = Dir.axis(dir);
         int slice = axis == 0 ? bx : (axis == 1 ? by : bz);
         int u = ua == 0 ? bx : (ua == 1 ? by : bz);
         int v = va == 0 ? bx : (va == 1 ? by : bz);
         this.keys[slot][slice * 256 + u + v * 16] = key;
         this.mergeInput++;
         this.touched[slot] = this.touched[slot] | 1 << slice;
      } else {
         boolean flip = VoxelLighting.flipDiagonal(this.cornerAo[0], this.cornerAo[1], this.cornerAo[2], this.cornerAo[3]);
         IntBuilder out = this.grid[slot];
         out.add(QuadFormat.gridHeader(bx, by, bz, dir, 1, 1, transform, flip));
         out.add(material | this.cornerAo[0] << 24 | this.cornerAo[1] << 26 | this.cornerAo[2] << 28 | this.cornerAo[3] << 30);
         out.add(this.cornerLight[0] | this.cornerLight[1] << 16);
         out.add(this.cornerLight[2] | this.cornerLight[3] << 16);
      }
   }

   private void cornerLighting(int[] flags, byte[] light, int dir, int cx, int cy, int cz, boolean ao) {
      cx = clampPad(cx);
      cy = clampPad(cy);
      cz = clampPad(cz);
      int centerLight = light[Grid.index(cx, cy, cz)] & 255;
      if (!ao) {
         int flat = VoxelLighting.flatLight(centerLight);
         Arrays.fill(this.cornerLight, flat);
         Arrays.fill(this.cornerAo, 3);
      } else {
         int[] u = Dir.U[dir];
         int[] v = Dir.V[dir];

         for (int c = 0; c < 4; c++) {
            int su = c != 1 && c != 2 ? -1 : 1;
            int sv = c >= 2 ? 1 : -1;
            int s1 = Grid.index(clampPad(cx + u[0] * su), clampPad(cy + u[1] * su), clampPad(cz + u[2] * su));
            int s2 = Grid.index(clampPad(cx + v[0] * sv), clampPad(cy + v[1] * sv), clampPad(cz + v[2] * sv));
            int cc = Grid.index(clampPad(cx + u[0] * su + v[0] * sv), clampPad(cy + u[1] * su + v[1] * sv), clampPad(cz + u[2] * su + v[2] * sv));
            int f1 = flags[s1];
            int f2 = flags[s2];
            int fc = flags[cc];
            this.cornerAo[c] = VoxelLighting.aoLevel((f1 & 64) != 0, (f2 & 64) != 0, (fc & 64) != 0);
            this.cornerLight[c] = VoxelLighting.cornerLight(
               centerLight, light[s1] & 255, light[s2] & 255, light[cc] & 255, (f1 & 2) != 0, (f2 & 2) != 0, (fc & 2) != 0
            );
         }
      }
   }

   private static int clampPad(int value) {
      return value < 0 ? 0 : Math.min(value, 17);
   }

   private float component(int k, int axis) {
      return axis == 0 ? this.vx[k] : (axis == 1 ? this.vy[k] : this.vz[k]);
   }

   private void emitFree(int[] quads, int qo, int dir, int layer, int px, int py, int pz, int tint, float shade, boolean aligned) {
      int[] uAxis = Dir.U[dir];
      int[] vAxis = Dir.V[dir];
      int ua = uAxis[0] != 0 ? 0 : (uAxis[1] != 0 ? 1 : 2);
      int va = vAxis[0] != 0 ? 0 : (vAxis[1] != 0 ? 1 : 2);
      IntBuilder out = this.free[layer];
      float sx = px - 1;
      float sy = py - 1;
      float sz = pz - 1;

      for (int k = 0; k < 4; k++) {
         int light;
         float brightness;
         if (aligned) {
            float fu = Math.clamp(this.component(k, ua), 0.0F, 1.0F);
            float fv = Math.clamp(this.component(k, va), 0.0F, 1.0F);
            float w0 = (1.0F - fu) * (1.0F - fv);
            float w1 = fu * (1.0F - fv);
            float w2 = fu * fv;
            float w3 = (1.0F - fu) * fv;
            int[] cl = this.cornerLight;
            float block = w0 * (cl[0] & 0xFF) + w1 * (cl[1] & 0xFF) + w2 * (cl[2] & 0xFF) + w3 * (cl[3] & 0xFF);
            float sky = w0 * (cl[0] >> 8) + w1 * (cl[1] >> 8) + w2 * (cl[2] >> 8) + w3 * (cl[3] >> 8);
            light = Math.round(block) | Math.round(sky) << 8;
            brightness = w0 * VoxelLighting.AO_BRIGHTNESS[this.cornerAo[0]]
               + w1 * VoxelLighting.AO_BRIGHTNESS[this.cornerAo[1]]
               + w2 * VoxelLighting.AO_BRIGHTNESS[this.cornerAo[2]]
               + w3 * VoxelLighting.AO_BRIGHTNESS[this.cornerAo[3]];
         } else {
            light = this.cornerLight[0];
            brightness = 1.0F;
         }

         float u = Float.intBitsToFloat(quads[qo + 21 + k * 2]);
         float v = Float.intBitsToFloat(quads[qo + 22 + k * 2]);
         out.add(QuadFormat.encodePosition(sx + this.vx[k]) | QuadFormat.encodePosition(sy + this.vy[k]) << 16);
         out.add(QuadFormat.encodePosition(sz + this.vz[k]) | light << 16);
         out.add(VoxelLighting.shadeColor(tint, shade * brightness));
         out.add(QuadFormat.encodeUnorm(u) | QuadFormat.encodeUnorm(v) << 16);
      }

      if (layer == 2) {
         this.centroids.add(sx + (this.vx[0] + this.vx[1] + this.vx[2] + this.vx[3]) * 0.25F);
         this.centroids.add(sy + (this.vy[0] + this.vy[1] + this.vy[2] + this.vy[3]) * 0.25F);
         this.centroids.add(sz + (this.vz[0] + this.vz[1] + this.vz[2] + this.vz[3]) * 0.25F);
      }
   }

   private void flushGreedy() {
      for (int layer = 0; layer < 2; layer++) {
         for (int dir = 0; dir < 6; dir++) {
            int slot = layer * 6 + dir;
            int touched = this.touched[slot];
            if (touched != 0) {
               this.touched[slot] = 0;
               long[] keys = this.keys[slot];
               int[] uAxis = Dir.U[dir];
               int[] vAxis = Dir.V[dir];
               int axis = Dir.axis(dir);
               IntBuilder out = this.grid[slot];
               int finalDir = dir;

               while (touched != 0) {
                  int slice = Integer.numberOfTrailingZeros(touched);
                  touched &= touched - 1;
                  System.arraycopy(keys, slice * 256, this.sliceKeys, 0, 256);
                  Arrays.fill(keys, slice * 256, slice * 256 + 256, 0L);
                  this.merger.merge(this.sliceKeys, (u, v, w, h, key) -> {
                     int x = axis == 0 ? slice : uAxis[0] * u + vAxis[0] * v;
                     int y = axis == 1 ? slice : uAxis[1] * u + vAxis[1] * v;
                     int z = axis == 2 ? slice : uAxis[2] * u + vAxis[2] * v;
                     int light = (int)(key & 65535L);
                     int ao = (int)(key >>> 16 & 3L);
                     int transform = (int)(key >>> 18 & 7L);
                     int material = (int)(key >>> 21 & 16777215L);
                     this.mergeOutput++;
                     out.add(QuadFormat.gridHeader(x, y, z, finalDir, w, h, transform, false));
                     out.add(material | ao * 85 << 24);
                     out.add(light | light << 16);
                     out.add(light | light << 16);
                  });
               }
            }
         }
      }
   }

   private int write(int[] out) {
      int p = 20;

      for (int i = 0; i < 12; i++) {
         out[i] = this.grid[i].size;
         System.arraycopy(this.grid[i].data, 0, out, p, this.grid[i].size);
         p += this.grid[i].size;
      }

      for (int i = 0; i < 3; i++) {
         out[12 + i] = this.free[i].size;
         System.arraycopy(this.free[i].data, 0, out, p, this.free[i].size);
         p += this.free[i].size;
      }

      out[15] = this.centroids.size;

      for (int i = 0; i < this.centroids.size; i++) {
         out[p++] = Float.floatToRawIntBits(this.centroids.data[i]);
      }

      out[16] = this.paletteOut.size / 2;
      System.arraycopy(this.paletteOut.data, 0, out, p, this.paletteOut.size);
      p += this.paletteOut.size;
      out[17] = this.mergeInput;
      out[18] = this.mergeOutput;
      out[19] = p;
      return p;
   }
}
