package dev.thorium.misc;

import dev.thorium.cull.Culling;
import dev.thorium.mesh.MeshCache;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.render.TerrainStorage;
import dev.thorium.world.BuildStats;
import dev.thorium.world.SectionManager;
import dev.thorium.world.ThoriumWorld;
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
    ThoriumWorld world = ThoriumWorld.INSTANCE;
    String fps = Minecraft.getInstance().getFps() + " fps";
    TerrainPipeline pipeline = world.pipeline().orElse(null);
    SectionManager manager = world.manager().orElse(null);
    if (pipeline == null || manager == null) {
      return fps + " | Thorium terrain off | " + culled();
    }
    return String.join(
        " | ",
        fps,
        drawing(world, pipeline),
        building(manager),
        memory(pipeline.storage(), manager.cacheUse()),
        culled());
  }

  private static String drawing(ThoriumWorld world, TerrainPipeline pipeline) {
    TerrainPipeline.DrawStats stats = pipeline.stats();
    String byKind =
        stats.quads().mapToObj(quads -> quads / THOUSAND + "k").collect(Collectors.joining(" "));
    return String.format(
        Locale.ROOT,
        "visible sections %d (%d not built yet), draws %d (%d before merging), quads %dk (%s),"
            + " face groups skipped %d, water gaps %d",
        world.visibleSections().size(),
        world.visibleSections().stream().filter(section -> !section.built).count(),
        stats.draws(),
        stats.ranges(),
        stats.opaqueQuads() / THOUSAND,
        byKind,
        stats.left().groupsSkipped(),
        stats.left().translucentMissing());
  }

  private static String building(SectionManager manager) {
    BuildStats stats = manager.stats();
    long built = Math.max(1L, stats.built());
    return String.format(
        Locale.ROOT,
        "builds pending %d, built %d (%d early), %.0f us/section, %d quads/section,"
            + " greedy %d->%d faces",
        manager.pendingBuilds(),
        stats.built(),
        stats.builtEarly(),
        stats.nanos() / NANOS_PER_MICRO / built,
        stats.quads() / built,
        stats.mergeInput(),
        stats.mergeOutput());
  }

  private static String memory(TerrainStorage storage, MeshCache.Use cache) {
    return String.format(
        Locale.ROOT,
        "VRAM %d/%d MB, %d sections only in RAM, %d evictions, %d restores,"
            + " RAM cache %d MB (%d reused, %d built)",
        storage.usedBytes() / MEGABYTE,
        storage.budgetBytes() / MEGABYTE,
        storage.evictedCount(),
        storage.evictedTotal(),
        storage.restoredTotal(),
        cache.bytes() / MEGABYTE,
        cache.hits(),
        cache.misses());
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
