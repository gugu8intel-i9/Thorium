package dev.thorium.mesh;

import dev.thorium.nativebridge.NativeCore;
import java.util.Arrays;
import java.util.Random;
import org.jspecify.annotations.Nullable;

public final class MeshParity {
   private MeshParity() {
   }

   @Nullable
   public static String checkKernel(NativeCore core, long seed) {
      Random random = new Random(seed);
      MeshKernel kernel = new MeshKernel();

      for (int round = 0; round < 24; round++) {
         int[] flags = new int[5832];
         byte[] light = new byte[5832];

         for (int i = 0; i < 5832; i++) {
            int r = random.nextInt(10);
            flags[i] = r < 3 ? 66 : (r < 4 ? 64 : 1);
            light[i] = (byte)random.nextInt(256);
         }

         int quadCount = 40 + random.nextInt(60);
         int[] quads = new int[quadCount * 32];

         for (int q = 0; q < quadCount; q++) {
            int o = q * 32;
            int dir = random.nextInt(6);
            boolean full = random.nextInt(3) != 0;
            int axis = Dir.axis(dir);
            float plane = full ? (Dir.positive(dir) ? 1.0F : 0.0F) : (random.nextInt(3) == 0 ? random.nextFloat() : 0.5F);
            quads[o] = random.nextInt(3) == 0 ? 6 : dir;
            quads[o + 1] = dir;
            quads[o + 2] = random.nextInt(3);
            boolean aligned = random.nextInt(5) != 0;
            quads[o + 3] = (aligned ? 1 : 0) | (random.nextBoolean() ? 2 : 0) | (random.nextBoolean() ? 4 : 0) | (random.nextBoolean() ? 8 : 0);
            quads[o + 4] = random.nextInt(8);
            quads[o + 5] = random.nextInt(40);
            quads[o + 6] = full && random.nextBoolean() ? random.nextInt(8) : -1;
            quads[o + 7] = random.nextInt(4) == 0 ? random.nextInt(16) : 0;
            quads[o + 8] = Float.floatToRawIntBits(plane);
            int[] u = Dir.U[dir];
            int[] v = Dir.V[dir];

            for (int k = 0; k < 4; k++) {
               float cu = full ? (k != 1 && k != 2 ? 0.0F : 1.0F) : random.nextFloat();
               float cv = full ? (k >= 2 ? 1.0F : 0.0F) : random.nextFloat();
               float[] p = new float[3];
               p[axis] = aligned ? plane : random.nextFloat();
               p[u[0] != 0 ? 0 : (u[1] != 0 ? 1 : 2)] = cu;
               p[v[0] != 0 ? 0 : (v[1] != 0 ? 1 : 2)] = cv;

               for (int a = 0; a < 3; a++) {
                  quads[o + 9 + k * 3 + a] = Float.floatToRawIntBits(p[a]);
               }

               quads[o + 21 + k * 2] = Float.floatToRawIntBits(random.nextFloat());
               quads[o + 22 + k * 2] = Float.floatToRawIntBits(random.nextFloat());
            }
         }

         int cellCount = 50 + random.nextInt(300);
         int[] cells = new int[cellCount * 16];
         int emit = 0;

         for (int c = 0; c < cellCount; c++) {
            int o = c * 16;
            cells[o] = Grid.index(1 + random.nextInt(16), 1 + random.nextInt(16), 1 + random.nextInt(16));
            cells[o + 1] = random.nextInt(64);
            int first = random.nextInt(quadCount);
            int count = 1 + random.nextInt(Math.min(8, quadCount - first));
            cells[o + 2] = first;
            cells[o + 3] = count;
            emit += count;
            cells[o + 4] = random.nextInt(6) == 0 ? 1 : 0;
            boolean offset = random.nextInt(5) == 0;
            cells[o + 5] = Float.floatToRawIntBits(offset ? (random.nextFloat() - 0.5F) * 0.5F : 0.0F);
            cells[o + 6] = Float.floatToRawIntBits(offset ? -random.nextFloat() * 0.2F : 0.0F);
            cells[o + 7] = Float.floatToRawIntBits(offset ? (random.nextFloat() - 0.5F) * 0.5F : 0.0F);

            for (int t = 0; t < 8; t++) {
               cells[o + 8 + t] = random.nextInt(3) == 0 ? -1 : 0xFF000000 | random.nextInt(16777216);
            }
         }

         float[] shade = new float[]{0.5F, 1.0F, 0.8F, 0.8F, 0.6F, 0.6F};
         int[] group = new int[5832];
         float[] height = new float[5832];

         for (int i = 0; i < 5832; i++) {
            if ((flags[i] & 2) == 0 && random.nextInt(3) == 0) {
               group[i] = 1 + random.nextInt(2);
               height[i] = random.nextInt(4) == 0 ? 0.8888889F : random.nextFloat();
            }
         }

         int fluidCount = 20 + random.nextInt(100);
         int[] fluids = new int[fluidCount * 24];

         for (int f = 0; f < fluidCount; f++) {
            int o = f * 24;
            int index = Grid.index(1 + random.nextInt(16), 1 + random.nextInt(16), 1 + random.nextInt(16));
            group[index] = 1 + random.nextInt(2);
            fluids[o] = index;
            fluids[o + 1] = random.nextBoolean() ? 2 : 0;
            fluids[o + 2] = random.nextInt(3) == 0 ? -1 : 0xFF000000 | random.nextInt(16777216);
            fluids[o + 3] = group[index];
            fluids[o + 4] = Float.floatToRawIntBits(height[index]);

            for (int k = 5; k < 21; k++) {
               fluids[o + k] = Float.floatToRawIntBits(random.nextFloat());
            }

            fluids[o + 21] = random.nextInt(2);
            emit += 6;
         }

         int[] javaOut = new int[MeshKernel.outputBound(emit)];
         int[] nativeOut = new int[javaOut.length];
         int a = kernel.run(cells, cellCount, quads, flags, light, shade, fluids, fluidCount, group, height, javaOut);
         int b = core.meshBlocks(cells, cellCount, quads, quadCount, flags, light, shade, fluids, fluidCount, group, height, nativeOut, false);
         if (a != b || !Arrays.equals(javaOut, 0, a, nativeOut, 0, b)) {
            return "mesh kernel";
         }
      }

      return null;
   }
}
