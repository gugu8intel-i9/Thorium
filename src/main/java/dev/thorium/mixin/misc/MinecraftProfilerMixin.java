package dev.thorium.mixin.misc;

import dev.thorium.misc.FrameProfiler;
import dev.thorium.misc.PartCosts;
import dev.thorium.render.TerrainTuner;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Minecraft.class})
public abstract class MinecraftProfilerMixin {
   @Inject(
      method = {"runTick"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/Minecraft;tick()V"
      )}
   )
   private void thorium$tickStart(boolean advanceGameTime, CallbackInfo ci) {
      FrameProfiler.begin(0);
   }

   @Inject(
      method = {"runTick"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/Minecraft;tick()V",
         shift = Shift.AFTER
      )}
   )
   private void thorium$tickEnd(boolean advanceGameTime, CallbackInfo ci) {
      FrameProfiler.end(0);
   }

   @Inject(
      method = {"renderFrame"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/GameRenderer;extract(Lnet/minecraft/client/DeltaTracker;Z)V"
      )}
   )
   private void thorium$extractStart(boolean advanceGameTime, CallbackInfo ci) {
      FrameProfiler.begin(1);
   }

   @Inject(
      method = {"renderFrame"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/GameRenderer;extract(Lnet/minecraft/client/DeltaTracker;Z)V",
         shift = Shift.AFTER
      )}
   )
   private void thorium$extractEnd(boolean advanceGameTime, CallbackInfo ci) {
      FrameProfiler.end(1);
   }

   @Inject(
      method = {"renderFrame"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/GameRenderer;render()V"
      )}
   )
   private void thorium$renderStart(boolean advanceGameTime, CallbackInfo ci) {
      FrameProfiler.begin(4);
   }

   @Inject(
      method = {"renderFrame"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/GameRenderer;render()V",
         shift = Shift.AFTER
      )}
   )
   private void thorium$renderEnd(boolean advanceGameTime, CallbackInfo ci) {
      FrameProfiler.end(4);
      FrameProfiler.begin(5);
   }

   @Inject(
      method = {"renderFrame"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/api/device/GpuSurface;present()V",
         shift = Shift.AFTER
      )}
   )
   private void thorium$presentEnd(boolean advanceGameTime, CallbackInfo ci) {
      FrameProfiler.end(5);
      FrameProfiler.endFrame();
      long now = System.nanoTime();
      TerrainTuner.INSTANCE.onFrame(now);
      PartCosts.INSTANCE.onFrame(now);
   }
}
