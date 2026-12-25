package dev.thorium.mixin.misc;

import dev.thorium.compat.Shaders;
import dev.thorium.misc.FrameProfiler;
import dev.thorium.misc.GpuProfiler;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.world.ThoriumWorld;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.debug.DebugEntryFps;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({DebugEntryFps.class})
public class DebugEntryFpsMixin {
   private static final String THORIUM_VERSION = FabricLoader.getInstance()
      .getModContainer("thorium")
      .map(m -> m.getMetadata().getVersion().getFriendlyString())
      .orElse("");

   @Inject(
      method = {"display"},
      at = {@At("TAIL")}
   )
   private void thorium$renderer(
      DebugScreenDisplayer displayer, @Nullable Level level, @Nullable LevelChunk clientChunk, @Nullable LevelChunk serverChunk, CallbackInfo ci
   ) {
      displayer.addPriorityLine(thorium$line());
      displayer.addPriorityLine(FrameProfiler.limitLine());
      String parts = GpuProfiler.topParts(5);
      if (!parts.isEmpty()) {
         displayer.addPriorityLine(parts);
      }
   }

   private static String thorium$line() {
      ThoriumWorld world = ThoriumWorld.INSTANCE;
      TerrainPipeline pipeline = world.pipeline();
      if (world.isActive() && pipeline != null) {
         String how = pipeline.gpuCullingActive() ? "GPU culling" : pipeline.variant().describe();
         return "Terrain: Thorium " + THORIUM_VERSION + " renderer, tier "
            + pipeline.tier()
            + " ("
            + how
            + "), "
            + pipeline.statQuads / 1000L
            + "k quads, "
            + pipeline.statDraws
            + " draws";
      } else {
         return "Terrain: " + (Shaders.SODIUM ? "Sodium" : "vanilla") + " renderer (Thorium terrain off)";
      }
   }
}
