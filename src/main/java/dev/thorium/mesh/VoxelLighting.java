package dev.thorium.mesh;

public final class VoxelLighting {
   public static final float[] AO_BRIGHTNESS = new float[]{0.45F, 0.6F, 0.8F, 1.0F};

   private VoxelLighting() {
   }

   public static int aoLevel(boolean side1, boolean side2, boolean corner) {
      return side1 && side2 ? 0 : 3 - ((side1 ? 1 : 0) + (side2 ? 1 : 0) + (corner ? 1 : 0));
   }

   public static boolean flipDiagonal(int ao0, int ao1, int ao2, int ao3) {
      return ao0 + ao2 < ao1 + ao3;
   }

   public static int cornerLight(int center, int side1, int side2, int corner, boolean side1Solid, boolean side2Solid, boolean cornerSolid) {
      int block = center & 15;
      int sky = center >> 4 & 15;
      int count = 1;
      if (!side1Solid) {
         block += side1 & 15;
         sky += side1 >> 4 & 15;
         count++;
      }

      if (!side2Solid) {
         block += side2 & 15;
         sky += side2 >> 4 & 15;
         count++;
      }

      if (!cornerSolid && (!side1Solid || !side2Solid)) {
         block += corner & 15;
         sky += corner >> 4 & 15;
         count++;
      }

      int blockScaled = (block * 16 + count / 2) / count;
      int skyScaled = (sky * 16 + count / 2) / count;
      return Math.min(blockScaled, 240) | Math.min(skyScaled, 240) << 8;
   }

   public static int flatLight(int cell) {
      return (cell & 15) * 16 | (cell >> 4 & 15) * 16 << 8;
   }

   public static int withEmission(int scaledLight, int emission) {
      if (emission <= 0) {
         return scaledLight;
      } else {
         int block = Math.max(scaledLight & 0xFF, emission * 16);
         int sky = scaledLight >> 8 & 0xFF;
         return Math.min(block, 240) | sky << 8;
      }
   }

   public static int shadeColor(int argb, float factor) {
      int a = argb >>> 24;
      int r = Math.min(255, Math.round((argb >> 16 & 0xFF) * factor));
      int g = Math.min(255, Math.round((argb >> 8 & 0xFF) * factor));
      int b = Math.min(255, Math.round((argb & 0xFF) * factor));
      return a << 24 | r << 16 | g << 8 | b;
   }
}
