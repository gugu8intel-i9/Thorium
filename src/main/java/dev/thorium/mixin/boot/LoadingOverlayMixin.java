package dev.thorium.mixin.boot;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.thorium.boot.LateDataFixer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.screens.LoadingOverlay;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LoadingOverlay.class)
class LoadingOverlayMixin {
  @Shadow @Final private boolean fadeIn;

  /** At startup the title screen comes up when it is ready, not two seconds later. */
  @ModifyExpressionValue(method = "update", at = @At(value = "CONSTANT", args = "floatValue=2.0"))
  float thoriumNoFade(float original) {
    return this.fadeIn ? original : 0.0F;
  }

  @Inject(
      method = "update",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/gui/Gui;"
                      + "setOverlay(Lnet/minecraft/client/gui/screens/Overlay;)V"))
  void thoriumStarted(DeltaTracker unusedTime, CallbackInfo unusedCi) {
    if (!this.fadeIn) {
      LateDataFixer.prepare();
    }
  }
}
