package dev.thorium.mixin.terrain;

import com.mojang.blaze3d.resource.RenderTargetDescriptor;
import com.mojang.renderpearl.api.GpuFormat;
import org.joml.Vector4fc;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The full-screen water mask is only read when a boat is in view, so it is cleared then
 * (LevelRendererMixin), not every frame.
 */
@Mixin(RenderTargetDescriptor.class)
class WaterMaskClearMixin {
  @Shadow @Final private RenderTargetDescriptor.@Nullable TextureProperties color;
  @Shadow @Final private RenderTargetDescriptor.@Nullable TextureProperties depth;

  @Inject(
      method = "prepare(Lcom/mojang/blaze3d/pipeline/RenderTarget;)V",
      at = @At("HEAD"),
      cancellable = true)
  void thoriumSkipWaterMask(CallbackInfo ci) {
    if (this.depth != null || this.color == null || this.color.format() != GpuFormat.R32_FLOAT) {
      return;
    }
    Vector4fc clearColour = this.color.clearColor();
    if (clearColour != null && clearColour.x() == -1.0F) {
      ci.cancel();
    }
  }
}
