package dev.thorium.cull;

import dev.thorium.nativebridge.NativeCore;
import java.util.Arrays;
import java.util.Random;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

public final class CullParity {
   private CullParity() {
   }

   static boolean occludedNear(DepthPyramid p, double[] params, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
      double cx = Math.clamp(params[3], minX, maxX) - params[3];
      double cy = Math.clamp(params[4], minY, maxY) - params[4];
      double cz = Math.clamp(params[5], minZ, maxZ) - params[5];
      return cx * cx + cy * cy + cz * cz < params[6] * params[6] ? false : p.isOccluded(minX, minY, minZ, maxX, maxY, maxZ);
   }

   @Nullable
   public static String check(NativeCore core, long seed) {
      Random random = new Random(seed);

      for (int round = 0; round < 8; round++) {
         int w = 8 + random.nextInt(120);
         int h = 8 + random.nextInt(80);
         float[] depth = new float[w * h];

         for (int i = 0; i < depth.length; i++) {
            depth[i] = random.nextInt(4) == 0 ? 0.0F : random.nextFloat() * 0.002F;
         }

         Matrix4f projection = new Matrix4f()
            .perspective((float)Math.toRadians(70.0), (float)w / h, 0.05F, 512.0F, true)
            .rotateX(random.nextFloat() - 0.5F)
            .rotateY(random.nextFloat() * 6.28F);
         double ox = random.nextInt(2000) - 1000 + random.nextDouble();
         double oy = 60.0 + random.nextDouble() * 40.0;
         double oz = random.nextInt(2000) - 1000 + random.nextDouble();
         DepthPyramid p = new DepthPyramid();
         p.update(depth, w, h, projection, ox, oy, oz, true);
         float[] nativeBuilt = (float[])p.data.clone();
         Arrays.fill(nativeBuilt, depth.length, nativeBuilt.length, -1.0F);
         core.pyramidBuild(nativeBuilt, p.widths, p.heights, p.offsets);
         if (!Arrays.equals(nativeBuilt, p.data)) {
            return "depth pyramid";
         }

         double[] params = new double[7];
         p.fillParams(params, ox + random.nextDouble(), oy + random.nextDouble(), oz + random.nextDouble(), 3.0);
         int n = 300;
         double[] boxes = new double[n * 6];
         int[] sections = new int[n * 3];

         for (int i = 0; i < n; i++) {
            double size = 0.3 + random.nextDouble() * 16.0;

            for (int a = 0; a < 3; a++) {
               double origin = a == 0 ? ox : (a == 1 ? oy : oz);
               double min = origin + (random.nextDouble() - 0.5) * 300.0;
               boxes[i * 6 + a] = min;
               boxes[i * 6 + 3 + a] = min + size;
               sections[i * 3 + a] = (int)Math.floor((origin + (random.nextDouble() - 0.5) * 300.0) / 16.0);
            }
         }

         byte[] out = new byte[n];
         core.cullBoxes(p, params, boxes, n, out);
         byte[] sectionOut = new byte[n];
         core.cullSections(p, params, sections, n, sectionOut);

         for (int i = 0; i < n; i++) {
            int o = i * 6;
            boolean java = occludedNear(p, params, boxes[o], boxes[o + 1], boxes[o + 2], boxes[o + 3], boxes[o + 4], boxes[o + 5]);
            if (java != (out[i] != 0)) {
               return "box culling";
            }

            double x = sections[i * 3] * 16;
            double y = sections[i * 3 + 1] * 16;
            double z = sections[i * 3 + 2] * 16;
            int flags = HiZ.faceMask(x, y, z, params[3], params[4], params[5]);
            if (occludedNear(p, params, x, y, z, x + 16.0, y + 16.0, z + 16.0)) {
               flags |= 128;
            }

            if ((byte)flags != sectionOut[i]) {
               return "section culling";
            }
         }
      }

      return null;
   }
}
