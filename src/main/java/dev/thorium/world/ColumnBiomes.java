package dev.thorium.world;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Reads the biomes of a square of blocks at one height. Since 26.4 chunks store one biome per
 * block.
 */
final class ColumnBiomes {
  private static final int SIZES = 64;
  private static final ThreadLocal<Biome[][]> REUSED =
      ThreadLocal.withInitial(() -> new Biome[SIZES][]);

  private ColumnBiomes() {}

  /** A square of blocks, {@code size} on each side, from its lowest corner. */
  record Square(int x, int y, int z, int size) {}

  /** Row by row along x. The array is reused by the thread's next call with the same size. */
  static Biome[] read(LevelReader level, Square square) {
    Biome[] out = array(square.size);
    int endX = square.x + square.size;
    int endZ = square.z + square.size;
    for (int cz = square.z >> 4; cz <= (endZ - 1) >> 4; cz++) {
      for (int cx = square.x >> 4; cx <= (endX - 1) >> 4; cx++) {
        copyChunk(level, new ChunkPos(cx, cz), square, out);
      }
    }
    return out;
  }

  private static void copyChunk(LevelReader level, ChunkPos at, Square square, Biome[] out) {
    ChunkAccess chunk = level.getChunk(at.x(), at.z(), ChunkStatus.BIOMES, false);
    int endX = Math.min(square.x + square.size, at.getMaxBlockX() + 1);
    int endZ = Math.min(square.z + square.size, at.getMaxBlockZ() + 1);
    for (int z = Math.max(square.z, at.getMinBlockZ()); z < endZ; z++) {
      int row = (z - square.z) * square.size - square.x;
      for (int x = Math.max(square.x, at.getMinBlockX()); x < endX; x++) {
        out[row + x] =
            (chunk != null
                    ? chunk.getBiome(x, square.y, z)
                    : level.getUncachedBiome(x, square.y, z))
                .value();
      }
    }
  }

  private static Biome[] array(int size) {
    if (size >= SIZES) {
      return new Biome[size * size];
    }
    Biome[][] reused = REUSED.get();
    if (reused[size] == null) {
      reused[size] = new Biome[size * size];
    }
    return reused[size];
  }
}
