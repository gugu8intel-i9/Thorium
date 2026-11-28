package dev.thorium.world;

import dev.thorium.mixin.worldgen.BiomeManagerAccessor;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeManager.NoiseBiomeSource;

final class ColumnBiomes {
   private ColumnBiomes() {
   }

   static Holder<Biome>[] square(BiomeManager manager, int x0, int y, int z0, int size) {
      BiomeManagerAccessor access = (BiomeManagerAccessor)manager;
      long seed = access.thorium$zoomSeed();
      NoiseBiomeSource source = access.thorium$source();
      int qx0 = x0 - 2 >> 2;
      int qz0 = z0 - 2 >> 2;
      int qy0 = y - 2 >> 2;
      int nqx = (x0 + size - 1 - 2 >> 2) + 2 - qx0;
      int nqz = (z0 + size - 1 - 2 >> 2) + 2 - qz0;
      double[] fiddles = new double[nqx * 2 * nqz * 3];

      for (int i = 0; i < nqx; i++) {
         for (int k = 0; k < 2; k++) {
            for (int j = 0; j < nqz; j++) {
               int c = ((i * 2 + k) * nqz + j) * 3;
               int cx = qx0 + i;
               int cy = qy0 + k;
               int cz = qz0 + j;
               long r = next(seed, cx);
               r = next(r, cy);
               r = next(r, cz);
               r = next(r, cx);
               r = next(r, cy);
               r = next(r, cz);
               fiddles[c] = fiddle(r);
               r = next(r, seed);
               fiddles[c + 1] = fiddle(r);
               r = next(r, seed);
               fiddles[c + 2] = fiddle(r);
            }
         }
      }

      Holder<Biome>[] biomes = new Holder[nqx * 2 * nqz];
      Holder<Biome>[] out = new Holder[size * size];
      int absY = y - 2;
      double fractY = (absY & 3) / 4.0;

      for (int bz = 0; bz < size; bz++) {
         int absZ = z0 + bz - 2;
         int parentZ = absZ >> 2;
         double fractZ = (absZ & 3) / 4.0;

         for (int bx = 0; bx < size; bx++) {
            int absX = x0 + bx - 2;
            int parentX = absX >> 2;
            double fractX = (absX & 3) / 4.0;
            int minI = 0;
            double min = Double.POSITIVE_INFINITY;

            for (int i = 0; i < 8; i++) {
               boolean xEven = (i & 4) == 0;
               boolean yEven = (i & 2) == 0;
               boolean zEven = (i & 1) == 0;
               int c = (((parentX + (xEven ? 0 : 1) - qx0) * 2 + (yEven ? 0 : 1)) * nqz + parentZ + (zEven ? 0 : 1) - qz0) * 3;
               double dx = xEven ? fractX : fractX - 1.0;
               double dy = yEven ? fractY : fractY - 1.0;
               double dz = zEven ? fractZ : fractZ - 1.0;
               double next = square(dz + fiddles[c + 2]) + square(dy + fiddles[c + 1]) + square(dx + fiddles[c]);
               if (min > next) {
                  minI = i;
                  min = next;
               }
            }

            int ix = parentX + ((minI & 4) == 0 ? 0 : 1) - qx0;
            int k = (minI & 2) == 0 ? 0 : 1;
            int j = parentZ + ((minI & 1) == 0 ? 0 : 1) - qz0;
            int corner = (ix * 2 + k) * nqz + j;
            Holder<Biome> biome = biomes[corner];
            if (biome == null) {
               biome = biomes[corner] = source.getNoiseBiome(qx0 + ix, qy0 + k, qz0 + j);
            }

            out[bz * size + bx] = biome;
         }
      }

      return out;
   }

   private static long next(long rval, long c) {
      rval *= rval * 6364136223846793005L + 1442695040888963407L;
      return rval + c;
   }

   private static double fiddle(long rval) {
      double uniform = Math.floorMod(rval >> 24, 1024) / 1024.0;
      return (uniform - 0.5) * 0.9;
   }

   private static double square(double v) {
      return v * v;
   }
}
