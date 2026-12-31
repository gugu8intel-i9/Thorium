package dev.thorium.mixin.terrain;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.thorium.cull.HiZ;
import dev.thorium.gpu.GlIds;
import dev.thorium.misc.GpuProfiler;
import dev.thorium.misc.PartCosts;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.world.ThoriumWorld;
import net.minecraft.client.Minecraft;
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
   private void thorium$renderGroup(ChunkSectionLayerGroup group, RenderPass renderPass, GpuSampler sampler, GpuTextureView atlas, ChunkSectionsToRender.ImprovedFogTextures fog, boolean wireframe, boolean waterMask, CallbackInfo ci) {
      if (ThoriumWorld.INSTANCE.isActive()) {
         Minecraft mc = Minecraft.getInstance();
         if (group == ChunkSectionLayerGroup.TRANSLUCENT && ThoriumWorld.INSTANCE.pipeline() != null) {
            ThoriumWorld.INSTANCE.pipeline().setWaterMask(!waterMask ? 0 : Math.max(GlIds.texture(((LevelRendererAccessor)mc.levelRenderer).thorium$targets().waterMask.get().getColorTexture()), 0));
         }

         ThoriumWorld.INSTANCE.render(mc.gameRenderer.mainRenderTarget(),
            fog == null ? 0 : Math.max(GlIds.texture(fog.skyView().texture()), 0), group == ChunkSectionLayerGroup.TRANSLUCENT);
         thorium$afterGroup(group);
         ci.cancel();
      }
   }

   @Inject(
      method = {"renderGroup"},
      at = {@At("TAIL")}
   )
   private void thorium$afterVanillaGroup(ChunkSectionLayerGroup group, RenderPass renderPass, GpuSampler sampler, GpuTextureView atlas, ChunkSectionsToRender.ImprovedFogTextures fog, boolean wireframe, boolean waterMask, CallbackInfo ci) {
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

         if (thorium$frame++ % interval != 0 || PartCosts.skips(PartCosts.Part.HIDDEN)) {
            return;
         }

         Profiler.get().push("thorium_occlusion_capture");
         long start = System.nanoTime();
         GpuProfiler.begin(15);
         HiZ.INSTANCE.capture(net.minecraft.client.Minecraft.getInstance().gameRenderer.mainRenderTarget());
         GpuProfiler.end();
         double ms = (System.nanoTime() - start) / 1000000.0;
         thorium$captureMs = thorium$captureMs == 0.0 ? ms : thorium$captureMs + (ms - thorium$captureMs) * 0.1;
         Profiler.get().pop();
      }
   }
}
