package dev.thorium.mixin.terrain;

import com.llamalad7.mixinextras.sugar.Local;
import dev.thorium.cull.OcclusionCapture;
import dev.thorium.gpu.GlIds;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.world.ThoriumWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ChunkSectionsToRender.class})
public class ChunkSectionsToRenderMixin {
  @Unique private static final OcclusionCapture THORIUM_CAPTURE = new OcclusionCapture();

  @Inject(
      method = {"renderGroup"},
      at = {@At("HEAD")},
      cancellable = true)
  private void thoriumRenderGroup(
      CallbackInfo ci,
      @Local(argsOnly = true) ChunkSectionLayerGroup group,
      @Local(argsOnly = true) ChunkSectionsToRender.ImprovedFogTextures fog,
      @Local(argsOnly = true, ordinal = 1) boolean waterMask) {
    if (!ThoriumWorld.INSTANCE.isActive()) {
      return;
    }
    boolean translucent = group == ChunkSectionLayerGroup.TRANSLUCENT;
    TerrainPipeline pipeline = ThoriumWorld.INSTANCE.pipeline();
    if (translucent && pipeline != null) {
      pipeline.setWaterMask(waterMask ? thoriumWaterMask() : 0);
    }
    ThoriumWorld.INSTANCE.render(
        Minecraft.getInstance().gameRenderer.mainRenderTarget(),
        fog == null ? 0 : Math.max(GlIds.texture(fog.skyView().texture()), 0),
        translucent);
    thoriumAfterGroup(group);
    ci.cancel();
  }

  @Unique
  private static int thoriumWaterMask() {
    LevelRendererAccessor renderer = (LevelRendererAccessor) Minecraft.getInstance().levelRenderer;
    return Math.max(GlIds.texture(renderer.thoriumTargets().waterMask.get().getColorTexture()), 0);
  }

  @Inject(
      method = {"renderGroup"},
      at = {@At("TAIL")})
  private void thoriumAfterVanillaGroup(
      CallbackInfo unusedCi, @Local(argsOnly = true) ChunkSectionLayerGroup group) {
    thoriumAfterGroup(group);
  }

  @Unique
  private static void thoriumAfterGroup(ChunkSectionLayerGroup group) {
    if (group == ChunkSectionLayerGroup.OPAQUE) {
      THORIUM_CAPTURE.afterTerrain();
    }
  }
}
