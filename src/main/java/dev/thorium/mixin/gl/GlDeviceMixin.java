package dev.thorium.mixin.gl;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.gpu.UncheckedContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlDevice")
class GlDeviceMixin {
  @WrapOperation(
      method = "<init>",
      at =
          @At(
              value = "INVOKE",
              target = "Lorg/lwjgl/sdl/SDLVideo;SDL_GL_CreateContext(J)J",
              remap = false))
  long thoriumCreateContext(long window, Operation<Long> original) {
    long context = original.call(window);
    return context == 0L && UncheckedContext.takeBack() ? original.call(window) : context;
  }
}
