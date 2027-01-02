package dev.thorium.mixin.terrain;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.thorium.cull.HiZ;
import dev.thorium.misc.FrameProfiler;
import dev.thorium.nativebridge.LandFrame;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.world.ThoriumWorld;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({LevelRenderer.class})
abstract class LevelRendererMixin {
  @Shadow @Final private LevelRenderState levelRenderState;
  @Shadow @Final private OptionsRenderState optionsRenderState;

  @Shadow @Final private LevelTargetBundle targets;

  @Shadow
  public abstract CloudRenderer cloudRenderer();

  @Inject(
      method = {"render"},
      at = {@At("HEAD")})
  void thoriumBeginFrame(
      CallbackInfo unusedCi, @Local(argsOnly = true) CameraRenderState cameraState) {
    HiZ.INSTANCE.beginFrame(cameraState);
    if (!ThoriumWorld.INSTANCE.isActive()) {
      return;
    }
    TerrainPipeline pipeline = ThoriumWorld.INSTANCE.pipeline().orElse(null);
    if (pipeline != null) {
      // Only with improved fog does complete fog equal the sky behind it.
      boolean sky = this.optionsRenderState.improvedFog;
      pipeline.setFogEnds(
          sky
              ? new LandFrame.FogEnds(
                  cameraState.fogData.renderDistanceEnd, cameraState.fogData.environmentalEnd)
              : LandFrame.FogEnds.NONE);
    }
    FrameProfiler.begin(FrameProfiler.Phase.TERRAIN);
    ThoriumWorld.INSTANCE.beginFrame(cameraState, this.levelRenderState.chunkLoadingRenderState);
    FrameProfiler.end(FrameProfiler.Phase.TERRAIN);
  }

  @Inject(
      method = {"render"},
      at = {@At("RETURN")})
  void thoriumEndFrame(CallbackInfo unusedCi) {
    ThoriumWorld.INSTANCE.endFrame();
  }

  /** The clear that WaterMaskClearMixin leaves out, for the frames that need it. */
  @Inject(method = "executeWaterMask", at = @At("HEAD"), require = 1)
  void thoriumClearWaterMask(CallbackInfo unusedCi) {
    RenderSystem.getDevice()
        .createCommandEncoder()
        .clearColorTexture(this.targets.waterMask.get().getColorTexture(), new Vector4f(-1.0F));
  }

  @Inject(
      method = {"invalidateCompiledGeometry"},
      at = {@At("HEAD")},
      cancellable = true)
  void thoriumReset(
      CallbackInfo ci,
      @Local(argsOnly = true) ClientLevel level,
      @Local(argsOnly = true) Options options) {
    if (ThoriumWorld.INSTANCE.isActive()) {
      this.cloudRenderer().markForRebuild();
      ThoriumWorld.INSTANCE.reset(level, options);
      ci.cancel();
    }
  }

  @Inject(
      method = {"resetLevelRenderData"},
      at = {@At("HEAD")})
  void thoriumCloseLevel(CallbackInfo unusedCi) {
    HiZ.INSTANCE.reset();
    if (ThoriumWorld.INSTANCE.isActive()) {
      ThoriumWorld.INSTANCE.closeLevel();
    }
  }

  @Inject(
      method = {"repositionCamera"},
      at = {@At("HEAD")},
      cancellable = true)
  void thoriumNoViewArea(CallbackInfo ci) {
    if (ThoriumWorld.INSTANCE.isActive()) {
      ci.cancel();
    }
  }

  @Inject(
      method = {"compileSections"},
      at = {@At("HEAD")},
      cancellable = true)
  void thoriumNoVanillaCompile(CallbackInfo ci) {
    if (ThoriumWorld.INSTANCE.isActive()) {
      ci.cancel();
    }
  }

  @Inject(
      method = {"prepareChunkRenders", "prepareChunkRendersIndirect"},
      at = {@At("HEAD")},
      cancellable = true)
  void thoriumNoVanillaDraws(CallbackInfoReturnable<ChunkSectionsToRender> cir) {
    if (ThoriumWorld.INSTANCE.isActive()) {
      Map<ChunkSectionLayer, List<ChunkSectionsToRender.DrawSeparateDrawGroup>> empty =
          new EnumMap<>(ChunkSectionLayer.class);

      for (ChunkSectionLayer layer : ChunkSectionLayer.values()) {
        empty.put(layer, List.of());
      }

      // Never drawn from: Thorium takes over renderGroup while it is active.
      cir.setReturnValue(
          new ChunkSectionsToRender.DrawSeparate(null, empty, 0, new GpuBufferSlice[0]));
    }
  }

  @Inject(
      method = {"isSectionCompiledAndVisible"},
      at = {@At("HEAD")},
      cancellable = true)
  void thoriumSectionReady(BlockPos pos, long unusedGameTime, CallbackInfoReturnable<Boolean> cir) {
    if (ThoriumWorld.INSTANCE.isActive()) {
      cir.setReturnValue(ThoriumWorld.INSTANCE.isSectionReady(pos));
    }
  }

  @Inject(
      method = {"hasRenderedAllSections"},
      at = {@At("HEAD")},
      cancellable = true)
  void thoriumAllBuilt(CallbackInfoReturnable<Boolean> cir) {
    if (ThoriumWorld.INSTANCE.isActive()) {
      cir.setReturnValue(ThoriumWorld.INSTANCE.allBuilt());
    }
  }
}
