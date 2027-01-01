package dev.thorium.mixin.terrain;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.thorium.cull.HiZ;
import dev.thorium.gpu.GlIds;
import dev.thorium.misc.FramePart;
import dev.thorium.misc.GpuProfiler;
import dev.thorium.misc.PartCosts;
import dev.thorium.render.DrawTier;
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
  @Unique private static double thoriumCaptureMs;
  @Unique private static int thoriumFrame;

  @Inject(
      method = {"renderGroup"},
      at = {@At("HEAD")},
      cancellable = true)
  private void thoriumRenderGroup(
      ChunkSectionLayerGroup group,
      RenderPass unusedRenderPass,
      GpuSampler unusedSampler,
      GpuTextureView unusedAtlas,
      ChunkSectionsToRender.ImprovedFogTextures fog,
      boolean unusedWireframe,
      boolean waterMask,
      CallbackInfo ci) {
    if (ThoriumWorld.INSTANCE.isActive()) {
      Minecraft mc = Minecraft.getInstance();
      if (group == ChunkSectionLayerGroup.TRANSLUCENT && ThoriumWorld.INSTANCE.pipeline() != null) {
        ThoriumWorld.INSTANCE
            .pipeline()
            .setWaterMask(
                !waterMask
                    ? 0
                    : Math.max(
                        GlIds.texture(
                            ((LevelRendererAccessor) mc.levelRenderer)
                                .thoriumTargets()
                                .waterMask
                                .get()
                                .getColorTexture()),
                        0));
      }

      ThoriumWorld.INSTANCE.render(
          mc.gameRenderer.mainRenderTarget(),
          fog == null ? 0 : Math.max(GlIds.texture(fog.skyView().texture()), 0),
          group == ChunkSectionLayerGroup.TRANSLUCENT);
      thoriumAfterGroup(group);
      ci.cancel();
    }
  }

  @Inject(
      method = {"renderGroup"},
      at = {@At("TAIL")})
  private void thoriumAfterVanillaGroup(
      ChunkSectionLayerGroup group,
      RenderPass unusedRenderPass,
      GpuSampler unusedSampler,
      GpuTextureView unusedAtlas,
      ChunkSectionsToRender.ImprovedFogTextures unusedFog,
      boolean unusedWireframe,
      boolean unusedWaterMask,
      CallbackInfo unusedCi) {
    thoriumAfterGroup(group);
  }

  @Unique
  private static void thoriumAfterGroup(ChunkSectionLayerGroup group) {
    if (group == ChunkSectionLayerGroup.OPAQUE) {
      int interval = thoriumCaptureMs > 1.5 ? 3 : (thoriumCaptureMs > 0.75 ? 2 : 1);
      TerrainPipeline pipeline = ThoriumWorld.INSTANCE.pipeline();
      if (pipeline != null && pipeline.tier() == DrawTier.C) {
        interval = Math.max(interval, 2);
      }

      if (thoriumFrame++ % interval != 0 || PartCosts.skips(PartCosts.Part.HIDDEN)) {
        return;
      }

      Profiler.get().push("thorium_occlusion_capture");
      long start = System.nanoTime();
      GpuProfiler.SECTIONS.begin(FramePart.DEPTH_COPY);
      HiZ.INSTANCE.capture(
          net.minecraft.client.Minecraft.getInstance().gameRenderer.mainRenderTarget());
      GpuProfiler.SECTIONS.end();
      double ms = (System.nanoTime() - start) / 1000000.0;
      thoriumCaptureMs =
          thoriumCaptureMs == 0.0 ? ms : thoriumCaptureMs + (ms - thoriumCaptureMs) * 0.1;
      Profiler.get().pop();
    }
  }
}
