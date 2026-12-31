package dev.thorium.world;

import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** The biomes of a size x size square of blocks at one height. Since 26.4 chunks store one biome per block. */
final class ColumnBiomes {
   private static final int SIZES = 64;
   private static final ThreadLocal<Holder<Biome>[][]> REUSED = ThreadLocal.withInitial(() -> new Holder[SIZES][]);

   private ColumnBiomes() {
   }

   /** The array is reused by the thread's next call with the same size. */
   @SuppressWarnings("unchecked")
   static Holder<Biome>[] square(LevelReader level, int x0, int y, int z0, int size) {
      Holder<Biome>[][] reused = REUSED.get();
      Holder<Biome>[] out = size < SIZES ? reused[size] : null;
      if (out == null) {
         out = new Holder[size * size];
         if (size < SIZES) {
            reused[size] = out;
         }
      }

      for (int cz = z0 >> 4; cz <= z0 + size - 1 >> 4; cz++) {
         for (int cx = x0 >> 4; cx <= x0 + size - 1 >> 4; cx++) {
            ChunkAccess chunk = level.getChunk(cx, cz, ChunkStatus.BIOMES, false);
            for (int z = Math.max(z0, cz << 4); z < Math.min(z0 + size, cz + 1 << 4); z++) {
               for (int x = Math.max(x0, cx << 4); x < Math.min(x0 + size, cx + 1 << 4); x++) {
                  out[(z - z0) * size + x - x0] = chunk != null ? chunk.getBiome(x, y, z) : level.getUncachedBiome(x, y, z);
               }
            }
         }
      }
      return out;
   }
}
