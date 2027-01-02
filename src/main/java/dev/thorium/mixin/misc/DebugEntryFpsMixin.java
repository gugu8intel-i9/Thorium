package dev.thorium.mixin.misc;

import com.llamalad7.mixinextras.sugar.Local;
import dev.thorium.compat.Shaders;
import dev.thorium.misc.FrameReport;
import dev.thorium.nativebridge.LandStats;
import dev.thorium.nativebridge.Tuning;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.world.ThoriumWorld;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.debug.DebugEntryFps;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({DebugEntryFps.class})
class DebugEntryFpsMixin {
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
  void thoriumRenderer(
      CallbackInfo unusedCi, @Local(argsOnly = true) DebugScreenDisplayer displayer) {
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
    TerrainPipeline pipeline = world.pipeline().orElse(null);
    if (world.isActive() && pipeline != null) {
      LandStats stats = pipeline.stats();
      return "Terrain: Thorium "
          + THORIUM_VERSION
          + " renderer, tier "
          + pipeline.tier()
          + " ("
          + Tuning.read(Tuning.Text.WORDS)
          + "), "
          + stats.get(LandStats.Count.OPAQUE_FACES) / 1000L
          + "k quads, "
          + stats.get(LandStats.Count.DRAWS)
          + " draws";
    }

    return "Terrain: "
        + (Shaders.SODIUM ? "Sodium" : "vanilla")
        + " renderer (Thorium terrain off)";
  }
}
