package dev.thorium.mixin.terrain;

import com.mojang.blaze3d.textures.GpuSampler;
import dev.thorium.cull.HiZ;
import dev.thorium.misc.GpuProfiler;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.world.ThoriumWorld;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.util.profiling.Profiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ChunkSectionsToRender.class})
public class ChunkSectionsToRenderMixin {
   @Unique
   private static double thorium$captureMs;
   @Unique
   private static int thorium$frame;

   @Inject(
      method = {"renderGroup"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$renderGroup(ChunkSectionLayerGroup group, GpuSampler sampler, CallbackInfo ci) {
      if (ThoriumWorld.INSTANCE.isActive()) {
         ThoriumWorld.INSTANCE.render(group.outputTarget(), group == ChunkSectionLayerGroup.TRANSLUCENT);
         thorium$afterGroup(group);
         ci.cancel();
      }
   }

   @Inject(
      method = {"renderGroup"},
      at = {@At("TAIL")}
   )
   private void thorium$afterVanillaGroup(ChunkSectionLayerGroup group, GpuSampler sampler, CallbackInfo ci) {
      thorium$afterGroup(group);
   }

   @Unique
   private static void thorium$afterGroup(ChunkSectionLayerGroup group) {
      if (group == ChunkSectionLayerGroup.OPAQUE) {
         int interval = thorium$captureMs > 1.5 ? 3 : (thorium$captureMs > 0.75 ? 2 : 1);
         TerrainPipeline pipeline = ThoriumWorld.INSTANCE.pipeline();
         if (pipeline != null && pipeline.tier() == TerrainPipeline.Tier.C) {
            interval = Math.max(interval, 2);
         }

         if (thorium$frame++ % interval != 0) {
            return;
         }

         Profiler.get().push("thorium_occlusion_capture");
         long start = System.nanoTime();
         GpuProfiler.begin(15);
         HiZ.INSTANCE.capture(group.outputTarget());
         GpuProfiler.end();
         double ms = (System.nanoTime() - start) / 1000000.0;
         thorium$captureMs = thorium$captureMs == 0.0 ? ms : thorium$captureMs + (ms - thorium$captureMs) * 0.1;
         Profiler.get().pop();
      }
   }
}
