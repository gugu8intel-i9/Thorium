package dev.thorium.mixin.misc;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.misc.FrameProfiler;
import dev.thorium.misc.GpuProfiler;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({GameRenderer.class})
public class GameRendererProfileMixin {
   @Inject(
      method = {"render"},
      at = {@At("HEAD")}
   )
   private void thorium$profileStart(CallbackInfo ci) {
      GpuProfiler.beginFrame();
   }

   @Inject(
      method = {"render"},
      at = {@At("RETURN")}
   )
   private void thorium$profileEnd(CallbackInfo ci) {
      GpuProfiler.endFrame();
   }

   @WrapOperation(
      method = {"render"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V"
      )}
   )
   private void thorium$renderLevel(GameRenderer instance, Operation<Void> original) {
      FrameProfiler.begin(2);
      original.call(new Object[]{instance});
      FrameProfiler.end(2);
   }
}
