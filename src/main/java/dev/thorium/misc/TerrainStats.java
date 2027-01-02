package dev.thorium.misc;

import dev.thorium.cull.Culling;
import dev.thorium.nativebridge.LandStats;
import dev.thorium.nativebridge.LandStats.Count;
import dev.thorium.world.SectionManager;
import dev.thorium.world.ThoriumWorld;
import java.util.EnumSet;
import java.util.Locale;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;

/** "/thorium stats": what the terrain renderer is doing. */
final class TerrainStats {
  private static final long THOUSAND = 1000L;
  private static final double NANOS_PER_MICRO = 1000.0;
  private static final long MEGABYTE = 1L << 20;

  private TerrainStats() {}

  static String line() {
    String fps = Minecraft.getInstance().getFps() + " fps";
    LandStats stats = ThoriumWorld.INSTANCE.manager().map(SectionManager::stats).orElse(null);
    if (stats == null) {
      return fps + " | Thorium terrain off | " + culled();
    }
    return String.join(" | ", fps, drawing(stats), building(stats), memory(stats), culled());
  }

  private static String drawing(LandStats stats) {
    String byKind =
        EnumSet.range(Count.SOLID_BLOCKS, Count.TRANSLUCENT).stream()
            .map(kind -> stats.get(kind) / THOUSAND + "k")
            .collect(Collectors.joining(" "));
    return String.format(
        Locale.ROOT,
        "visible sections %d (%d not built yet), draws %d (%d before merging), quads %dk (%s),"
            + " face groups skipped %d, water gaps %d",
        stats.get(Count.VISIBLE),
        stats.get(Count.UNBUILT),
        stats.get(Count.DRAWS),
        stats.get(Count.RUNS),
        stats.get(Count.OPAQUE_FACES) / THOUSAND,
        byKind,
        stats.get(Count.GROUPS_SKIPPED),
        stats.get(Count.WATER_MISSING));
  }

  private static String building(LandStats stats) {
    long built = Math.max(1L, stats.built());
    return String.format(
        Locale.ROOT,
        "builds pending %d, built %d (%d early), %.0f us/section, %d quads/section,"
            + " greedy %d->%d faces",
        stats.pendingBuilds(),
        stats.built(),
        stats.get(Count.BUILT_EARLY),
        stats.get(Count.BUILD_NANOS) / NANOS_PER_MICRO / built,
        stats.get(Count.BUILT_FACES) / built,
        stats.get(Count.FACES_BEFORE_JOINING),
        stats.get(Count.FACES_AFTER_JOINING));
  }

  private static String memory(LandStats stats) {
    return String.format(
        Locale.ROOT,
        "VRAM %d/%d MB, %d sections only in RAM, %d evictions, %d restores,"
            + " RAM cache %d MB (%d reused, %d built)",
        stats.get(Count.USED_BYTES) / MEGABYTE,
        stats.get(Count.BUDGET_BYTES) / MEGABYTE,
        stats.get(Count.ONLY_IN_MEMORY),
        stats.get(Count.EVICTED),
        stats.get(Count.RESTORED),
        stats.get(Count.CACHE_BYTES) / MEGABYTE,
        stats.get(Count.CACHE_HITS),
        stats.get(Count.CACHE_MISSES));
  }

  private static String culled() {
    return String.format(
        Locale.ROOT,
        "culled entities %d, block entities %d, particles %d, model sides %d",
        Culling.entitiesCulled(),
        Culling.blockEntitiesCulled(),
        Culling.particlesCulled(),
        Culling.sidesCulled());
  }
}
