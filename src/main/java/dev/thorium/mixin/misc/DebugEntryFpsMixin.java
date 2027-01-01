package dev.thorium.mixin.misc;

import dev.thorium.compat.Shaders;
import dev.thorium.misc.FrameReport;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.world.ThoriumWorld;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.debug.DebugEntryFps;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({DebugEntryFps.class})
public class DebugEntryFpsMixin {
  @Unique private static final int THORIUM_PARTS = 5;

  @Unique
  private static final String THORIUM_VERSION =
      FabricLoader.getInstance()
          .getModContainer("thorium")
          .map(m -> m.getMetadata().getVersion().getFriendlyString())
          .orElse("");

  @Inject(
      method = {"display"},
      at = {@At("TAIL")})
  private void thoriumRenderer(
      DebugScreenDisplayer displayer,
      @Nullable Level unusedLevel,
      @Nullable LevelChunk unusedClientChunk,
      @Nullable LevelChunk unusedServerChunk,
      CallbackInfo unusedCi) {
    displayer.addPriorityLine(thoriumLine());
    displayer.addPriorityLine(FrameReport.limitLine());
    String parts = FrameReport.topParts(THORIUM_PARTS);
    if (!parts.isEmpty()) {
      displayer.addPriorityLine(parts);
    }
  }

  @Unique
  private static String thoriumLine() {
    ThoriumWorld world = ThoriumWorld.INSTANCE;
    TerrainPipeline pipeline = world.pipeline();
    if (world.isActive() && pipeline != null) {
      String how = pipeline.gpuCullingActive() ? "GPU culling" : pipeline.variant().describe();
      return "Terrain: Thorium "
          + THORIUM_VERSION
          + " renderer, tier "
          + pipeline.tier()
          + " ("
          + how
          + "), "
          + pipeline.stats().opaqueQuads() / 1000L
          + "k quads, "
          + pipeline.stats().draws()
          + " draws";
    }

    return "Terrain: "
        + (Shaders.SODIUM ? "Sodium" : "vanilla")
        + " renderer (Thorium terrain off)";
  }
}
