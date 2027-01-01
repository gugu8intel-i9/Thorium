package dev.thorium.world;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;

/** Which chunks can be built, and which still wait for their light. */
final class LoadedChunks {
  private static final long LIGHT_WAIT_MS = 1000L;
  private final LongSet ready = new LongOpenHashSet();
  private final Long2LongMap unlit = new Long2LongOpenHashMap();

  boolean holds(int cx, int cz) {
    return this.ready.contains(ChunkPos.pack(cx, cz));
  }

  /** False when it was there already. */
  boolean add(int cx, int cz) {
    this.unlit.remove(ChunkPos.pack(cx, cz));
    return this.ready.add(ChunkPos.pack(cx, cz));
  }

  /** False when it was not there, or only waiting. */
  boolean remove(int cx, int cz) {
    this.unlit.remove(ChunkPos.pack(cx, cz));
    return this.ready.remove(ChunkPos.pack(cx, cz));
  }

  void waitForLight(int cx, int cz) {
    this.unlit.put(ChunkPos.pack(cx, cz), Util.getMillis());
  }

  /** Whether it was waiting. */
  boolean lit(int cx, int cz) {
    return this.unlit.remove(ChunkPos.pack(cx, cz)) != this.unlit.defaultReturnValue();
  }

  /** Light that never comes must not leave a hole in the world. */
  List<ChunkPos> overdue() {
    if (this.unlit.isEmpty()) {
      return List.of();
    }
    long now = Util.getMillis();
    return this.unlit.long2LongEntrySet().stream()
        .filter(wait -> now - wait.getLongValue() > LIGHT_WAIT_MS)
        .map(wait ->
            new ChunkPos(ChunkPos.getX(wait.getLongKey()), ChunkPos.getZ(wait.getLongKey())))
        .toList();
  }

  boolean withNeighbors(int cx, int cz) {
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        if (!this.holds(cx + dx, cz + dz)) {
          return false;
        }
      }
    }
    return true;
  }
}
