package dev.thorium.mixin.terrain;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.renderpearl.api.commands.RenderPass.Draw;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.thorium.cull.HiZ;
import dev.thorium.misc.FrameProfiler;
import dev.thorium.world.ThoriumWorld;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Options;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({LevelRenderer.class})
public abstract class LevelRendererMixin {
   @Shadow
   @Final
   private TextureManager textureManager;
   @Shadow
   @Final
   private LevelRenderState levelRenderState;
   @Shadow
   @Final
   private net.minecraft.client.renderer.state.OptionsRenderState optionsRenderState;

   @Shadow
   @Final
   private LevelTargetBundle targets;

   @Shadow
   public abstract CloudRenderer cloudRenderer();

   @Inject(
      method = {"render"},
      at = {@At("HEAD")}
   )
   private void thorium$beginFrame(
      GraphicsResourceAllocator resourceAllocator,
      boolean renderOutline,
      CameraRenderState cameraState,
      GpuBufferSlice fogBuffer,
      boolean consistentDepthRequired,
      CallbackInfo ci
   ) {
      HiZ.INSTANCE.beginFrame(cameraState);
      if (ThoriumWorld.INSTANCE.isActive() && ThoriumWorld.INSTANCE.pipeline() != null) {
         // Only with improved fog does complete fog equal the sky behind it.
         boolean sky = this.optionsRenderState.improvedFog;
         ThoriumWorld.INSTANCE.pipeline().setFogEnds(
            sky ? cameraState.fogData.renderDistanceEnd : Float.MAX_VALUE, sky ? cameraState.fogData.environmentalEnd : Float.MAX_VALUE
         );
      }
      if (ThoriumWorld.INSTANCE.isActive()) {
         FrameProfiler.begin(3);
         ThoriumWorld.INSTANCE.beginFrame(cameraState, this.levelRenderState.chunkLoadingRenderState);
         FrameProfiler.end(3);
      }
   }

   @Inject(
      method = {"render"},
      at = {@At("RETURN")}
   )
   private void thorium$endFrame(CallbackInfo ci) {
      ThoriumWorld.INSTANCE.endFrame();
   }

   /** The clear that WaterMaskClearMixin leaves out, for the frames that need it. */
   @Inject(method = "executeWaterMask", at = @At("HEAD"), require = 1)
   private void thorium$clearWaterMask(CallbackInfo ci) {
      RenderSystem.getDevice().createCommandEncoder().clearColorTexture(this.targets.waterMask.get().getColorTexture(), new Vector4f(-1.0F));
   }

   @Inject(
      method = {"invalidateCompiledGeometry"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$reset(ClientLevel level, Options options, Camera camera, BlockColors blockColors, CallbackInfo ci) {
      if (ThoriumWorld.INSTANCE.isActive()) {
         this.cloudRenderer().markForRebuild();
         ThoriumWorld.INSTANCE.reset(level, options);
         ci.cancel();
      }
   }

   @Inject(
      method = {"resetLevelRenderData"},
      at = {@At("HEAD")}
   )
   private void thorium$closeLevel(CallbackInfo ci) {
      HiZ.INSTANCE.reset();
      if (ThoriumWorld.INSTANCE.isActive()) {
         ThoriumWorld.INSTANCE.closeLevel();
      }
   }

   @Inject(
      method = {"repositionCamera"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$noViewArea(CameraRenderState camera, CallbackInfo ci) {
      if (ThoriumWorld.INSTANCE.isActive()) {
         ci.cancel();
      }
   }

   @Inject(
      method = {"compileSections"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$noVanillaCompile(CameraRenderState camera, CallbackInfo ci) {
      if (ThoriumWorld.INSTANCE.isActive()) {
         ci.cancel();
      }
   }

   @Inject(
      method = {"prepareChunkRenders", "prepareChunkRendersIndirect"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$noVanillaDraws(Matrix4fc modelViewMatrix, boolean respectTranslucentOrder, CallbackInfoReturnable<ChunkSectionsToRender> cir) {
      if (ThoriumWorld.INSTANCE.isActive()) {
         java.util.Map<ChunkSectionLayer, List<ChunkSectionsToRender.DrawSeparateDrawGroup>> empty = new EnumMap<>(ChunkSectionLayer.class);

         for (ChunkSectionLayer layer : ChunkSectionLayer.values()) {
            empty.put(layer, List.of());
         }

         // Never drawn from: Thorium takes over renderGroup while it is active.
         cir.setReturnValue(new ChunkSectionsToRender.DrawSeparate(null, empty, 0, new GpuBufferSlice[0]));
      }
   }

   @Inject(
      method = {"isSectionCompiledAndVisible"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$sectionReady(BlockPos pos, long gameTime, CallbackInfoReturnable<Boolean> cir) {
      if (ThoriumWorld.INSTANCE.isActive()) {
         cir.setReturnValue(ThoriumWorld.INSTANCE.isSectionReady(pos));
      }
   }

   @Inject(
      method = {"hasRenderedAllSections"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$allBuilt(CallbackInfoReturnable<Boolean> cir) {
      if (ThoriumWorld.INSTANCE.isActive()) {
         cir.setReturnValue(ThoriumWorld.INSTANCE.allBuilt());
      }
   }
}
