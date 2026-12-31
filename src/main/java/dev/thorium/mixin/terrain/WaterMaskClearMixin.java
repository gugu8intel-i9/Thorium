package dev.thorium.mixin.terrain;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.RenderTargetDescriptor;
import com.mojang.renderpearl.api.GpuFormat;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The full-screen water mask is only read when a boat is in view, so it is cleared then (LevelRendererMixin), not every frame. */
@Mixin(RenderTargetDescriptor.class)
public class WaterMaskClearMixin {
   @Shadow
   @Final
   private RenderTargetDescriptor.@Nullable TextureProperties color;
   @Shadow
   @Final
   private RenderTargetDescriptor.@Nullable TextureProperties depth;

   @Inject(method = "prepare(Lcom/mojang/blaze3d/pipeline/RenderTarget;)V", at = @At("HEAD"), cancellable = true)
   private void thorium$skipWaterMask(RenderTarget target, CallbackInfo ci) {
      if (this.depth == null && this.color != null && this.color.format() == GpuFormat.R32_FLOAT && this.color.clearColor().x() == -1.0F) {
         ci.cancel();
      }
   }
}
