package dev.thorium.mixin.boot;

import com.mojang.blaze3d.platform.NativeLibrariesBootstrap;
import dev.thorium.boot.WantedGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NativeLibrariesBootstrap.class)
class NativeLibrariesMixin {
  /** Vulkan still loads if OpenGL turns out not to work. */
  @Inject(method = "tryLoadingVulkan", at = @At("HEAD"), cancellable = true)
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static void thoriumOnlyIfWanted(CallbackInfoReturnable<Boolean> cir) {
    if (WantedGraphics.openGl()) {
      cir.setReturnValue(false);
    }
  }
}
