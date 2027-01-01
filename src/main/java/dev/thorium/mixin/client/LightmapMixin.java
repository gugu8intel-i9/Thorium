package dev.thorium.mixin.client;

import dev.thorium.client.Features;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightmapRenderStateExtractor.class)
public class LightmapMixin {
  @Inject(method = "extract", at = @At("RETURN"))
  private void thoriumFullbright(
      LightmapRenderState state, float unusedPartialTick, CallbackInfo unusedCi) {
    if (Features.FULLBRIGHT.on() && state.needsUpdate) {
      state.nightVisionEffectIntensity = 1.0F;
      state.nightVisionColor = LightmapRenderStateExtractor.WHITE;
    }
  }
}
