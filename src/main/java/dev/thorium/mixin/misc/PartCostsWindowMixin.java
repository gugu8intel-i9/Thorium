package dev.thorium.mixin.misc;

import dev.thorium.misc.PartCosts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder")
public class PartCostsWindowMixin {
   @Inject(method = "presentTexture", at = @At("HEAD"), cancellable = true)
   private void thorium$leaveOut(CallbackInfo ci) {
      if (PartCosts.skips(PartCosts.Part.WINDOW)) {
         ci.cancel();
      }
   }
}
