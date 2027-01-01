package dev.thorium.mixin.gl;

import com.mojang.renderpearl.backend.opengl.GlBackend;
import dev.thorium.gpu.UncheckedContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GlBackend.class)
class GlBackendMixin {
  @Inject(method = "createWindow", at = @At("HEAD"))
  void thoriumAskUnchecked(CallbackInfoReturnable<Long> unusedCir) {
    UncheckedContext.ask();
  }
}
