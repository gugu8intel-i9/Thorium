package dev.thorium.mixin.misc;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.misc.FrameProfiler;
import dev.thorium.misc.GpuProfiler;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({GameRenderer.class})
class GameRendererProfileMixin {
  @Inject(
      method = {"render"},
      at = {@At("HEAD")})
  void thoriumProfileStart(CallbackInfo unusedCi) {
    GpuProfiler.SECTIONS.beginFrame();
  }

  @Inject(
      method = {"render"},
      at = {@At("RETURN")})
  void thoriumProfileEnd(CallbackInfo unusedCi) {
    GpuProfiler.SECTIONS.endFrame();
  }

  @WrapOperation(
      method = {"render"},
      at = {
        @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V")
      })
  void thoriumRenderLevel(GameRenderer instance, Operation<Void> original) {
    FrameProfiler.begin(FrameProfiler.Phase.WORLD);
    original.call(new Object[] {instance});
    FrameProfiler.end(FrameProfiler.Phase.WORLD);
  }
}
