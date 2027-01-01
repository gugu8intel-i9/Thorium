package dev.thorium.mixin.client;

import dev.thorium.client.Lettering;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Measures the F3 screen's text in the size it is drawn at, so it fits its background. */
@Mixin(DebugScreenOverlay.class)
class DebugTextMixin {
  @ModifyArg(
      method = "extractRenderState",
      at =
          @At(
              value = "INVOKE",
              target = "Lorg/joml/Matrix3x2fStack;scale(FF)Lorg/joml/Matrix3x2f;",
              remap = false),
      index = 0)
  float thoriumMeasure(float scale) {
    Lettering.measureAt(scale);
    return scale;
  }

  @Inject(method = "extractRenderState", at = @At("RETURN"))
  void thoriumMeasured(CallbackInfo ci) {
    Lettering.measureAt(1.0F);
  }
}
