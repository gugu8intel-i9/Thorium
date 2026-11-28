package dev.thorium.cull;

import dev.thorium.nativebridge.NativeCore;
import org.joml.Matrix4f;

public final class DepthPyramid {
   private static final int MAX_TEXELS_PER_AXIS = 8;
   private static final int DILATION = 1;
   float[] data = new float[0];
   int[] widths = new int[0];
   int[] heights = new int[0];
   int[] offsets = new int[0];
   final float[] matrix = new float[16];
   private double originX;
   private double originY;
   private double originZ;
   boolean zeroToOne = true;
   private boolean valid;

   public void update(float[] depth, int width, int height, Matrix4f viewProjection, double originX, double originY, double originZ, boolean zeroToOne) {
      int levelCount = 1;
      int w = width;

      for (int h = height; w > 1 || h > 1; h = Math.max(1, (h + 1) / 2)) {
         levelCount++;
         w = Math.max(1, (w + 1) / 2);
      }

      if (this.widths.length != levelCount || this.widths[0] != width || this.heights[0] != height) {
         this.widths = new int[levelCount];
         this.heights = new int[levelCount];
         this.offsets = new int[levelCount];
         w = width;
         int h = height;
         int total = 0;

         for (int i = 0; i < levelCount; i++) {
            this.widths[i] = w;
            this.heights[i] = h;
            this.offsets[i] = total;
            total += w * h;
            w = Math.max(1, (w + 1) / 2);
            h = Math.max(1, (h + 1) / 2);
         }

         this.data = new float[total];
      }

      System.arraycopy(depth, 0, this.data, 0, width * height);
      NativeCore core = NativeCore.get();
      if (core != null) {
         core.pyramidBuild(this.data, this.widths, this.heights, this.offsets);
      } else {
         buildJava(this.data, this.widths, this.heights, this.offsets);
      }

      viewProjection.get(this.matrix);
      this.originX = originX;
      this.originY = originY;
      this.originZ = originZ;
      this.zeroToOne = zeroToOne;
      this.valid = true;
   }

   public static void buildJava(float[] data, int[] widths, int[] heights, int[] offsets) {
      for (int i = 1; i < widths.length; i++) {
         int sw = widths[i - 1];
         int sh = heights[i - 1];
         int dw = widths[i];
         int dh = heights[i];
         int so = offsets[i - 1];
         int d = offsets[i];

         for (int y = 0; y < dh; y++) {
            int y0 = Math.min(y * 2, sh - 1);
            int y1 = Math.min(y * 2 + 1, sh - 1);

            for (int x = 0; x < dw; x++) {
               int x0 = Math.min(x * 2, sw - 1);
               int x1 = Math.min(x * 2 + 1, sw - 1);
               data[d + y * dw + x] = Math.min(
                  Math.min(data[so + y0 * sw + x0], data[so + y0 * sw + x1]), Math.min(data[so + y1 * sw + x0], data[so + y1 * sw + x1])
               );
            }
         }
      }
   }

   public DepthPyramid.Levels levels() {
      return new DepthPyramid.Levels(this.data, this.widths, this.heights, this.offsets, this.matrix, this.zeroToOne);
   }

   public void invalidate() {
      this.valid = false;
   }

   public boolean isValid() {
      return this.valid;
   }

   public double originX() {
      return this.originX;
   }

   public double originY() {
      return this.originY;
   }

   public double originZ() {
      return this.originZ;
   }

   void fillParams(double[] out, double cameraX, double cameraY, double cameraZ, double near) {
      out[0] = this.originX;
      out[1] = this.originY;
      out[2] = this.originZ;
      out[3] = cameraX;
      out[4] = cameraY;
      out[5] = cameraZ;
      out[6] = near;
   }

   public boolean isOccluded(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
      if (!this.valid) {
         return false;
      } else {
         float[] m = this.matrix;
         float x0 = (float)(minX - this.originX);
         float y0 = (float)(minY - this.originY);
         float z0 = (float)(minZ - this.originZ);
         float x1 = (float)(maxX - this.originX);
         float y1 = (float)(maxY - this.originY);
         float z1 = (float)(maxZ - this.originZ);
         float minNx = Float.POSITIVE_INFINITY;
         float minNy = Float.POSITIVE_INFINITY;
         float maxNx = Float.NEGATIVE_INFINITY;
         float maxNy = Float.NEGATIVE_INFINITY;
         float nearest = Float.NEGATIVE_INFINITY;

         for (int i = 0; i < 8; i++) {
            float x = (i & 1) == 0 ? x0 : x1;
            float y = (i & 2) == 0 ? y0 : y1;
            float z = (i & 4) == 0 ? z0 : z1;
            float cx = m[0] * x + m[4] * y + m[8] * z + m[12];
            float cy = m[1] * x + m[5] * y + m[9] * z + m[13];
            float cz = m[2] * x + m[6] * y + m[10] * z + m[14];
            float w = m[3] * x + m[7] * y + m[11] * z + m[15];
            if (w <= 0.05F) {
               return false;
            }

            float nx = cx / w;
            float ny = cy / w;
            float nz = cz / w;
            float depth = this.zeroToOne ? nz : nz * 0.5F + 0.5F;
            minNx = Math.min(minNx, nx);
            maxNx = Math.max(maxNx, nx);
            minNy = Math.min(minNy, ny);
            maxNy = Math.max(maxNy, ny);
            nearest = Math.max(nearest, depth);
         }

         if (!(minNx < -1.0F) && !(minNy < -1.0F) && !(maxNx > 1.0F) && !(maxNy > 1.0F)) {
            int w0 = this.widths[0];
            int h0 = this.heights[0];
            int px0 = Math.max(0, (int)Math.floor((minNx * 0.5F + 0.5F) * w0) - 1);
            int py0 = Math.max(0, (int)Math.floor((minNy * 0.5F + 0.5F) * h0) - 1);
            int px1 = Math.min(w0 - 1, (int)Math.floor((maxNx * 0.5F + 0.5F) * w0) + 1);
            int py1 = Math.min(h0 - 1, (int)Math.floor((maxNy * 0.5F + 0.5F) * h0) + 1);
            int fine = this.levelFor(px0, py0, px1, py1, 8);
            int coarse = this.levelFor(px0, py0, px1, py1, 2);
            return this.hiddenAt(coarse, px0, py0, px1, py1, nearest) ? true : coarse != fine && this.hiddenAt(fine, px0, py0, px1, py1, nearest);
         } else {
            return false;
         }
      }
   }

   private int levelFor(int px0, int py0, int px1, int py1, int maxTexels) {
      int level = 0;

      while (level < this.widths.length - 1 && ((px1 >> level) - (px0 >> level) >= maxTexels || (py1 >> level) - (py0 >> level) >= maxTexels)) {
         level++;
      }

      return level;
   }

   private boolean hiddenAt(int level, int px0, int py0, int px1, int py1, float nearest) {
      int base = this.offsets[level];
      int lw = this.widths[level];
      int lh = this.heights[level];
      int lx1 = Math.min(px1 >> level, lw - 1);
      int ly1 = Math.min(py1 >> level, lh - 1);

      for (int y = py0 >> level; y <= ly1; y++) {
         for (int x = px0 >> level; x <= lx1; x++) {
            if (this.data[base + y * lw + x] <= nearest) {
               return false;
            }
         }
      }

      return true;
   }

   public record Levels(float[] data, int[] widths, int[] heights, int[] offsets, float[] matrix, boolean zeroToOne) {
   }
}
