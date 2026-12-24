package dev.thorium.world;

import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;

/** The biomes of a size x size square of blocks at one height (26.4 no longer exposes the zoomed biome lookup). */
final class ColumnBiomes {
   private ColumnBiomes() {
   }

   @SuppressWarnings("unchecked")
   static Holder<Biome>[] square(LevelReader level, int x0, int y, int z0, int size) {
      Holder<Biome>[] out = new Holder[size * size];
      for (int z = 0; z < size; z++) {
         for (int x = 0; x < size; x++) {
            out[z * size + x] = level.getBiome(x0 + x, y, z0 + z);
         }
      }
      return out;
   }
}
