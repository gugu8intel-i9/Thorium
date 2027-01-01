package dev.thorium.mixin.misc;

import dev.thorium.misc.FrameProfiler;
import dev.thorium.misc.PartCosts;
import dev.thorium.render.TerrainTuner;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Minecraft.class})
public abstract class MinecraftProfilerMixin {
  @Inject(
      method = {"runTick"},
      at = {@At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;tick()V")})
  private void thoriumTickStart(CallbackInfo unusedCi) {
    FrameProfiler.begin(FrameProfiler.Phase.TICK);
  }

  @Inject(
      method = {"runTick"},
      at = {
        @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;tick()V",
            shift = Shift.AFTER)
      })
  private void thoriumTickEnd(CallbackInfo unusedCi) {
    FrameProfiler.end(FrameProfiler.Phase.TICK);
  }

  @Inject(
      method = {"renderFrame"},
      at = {
        @At(
            value = "INVOKE",
            target =
                "Lnet/minecraft/client/renderer/GameRenderer;extract(Lnet/minecraft/client/DeltaTracker;Z)V")
      })
  private void thoriumExtractStart(CallbackInfo unusedCi) {
    FrameProfiler.begin(FrameProfiler.Phase.PREPARE);
  }

  @Inject(
      method = {"renderFrame"},
      at = {
        @At(
            value = "INVOKE",
            target =
                "Lnet/minecraft/client/renderer/GameRenderer;extract(Lnet/minecraft/client/DeltaTracker;Z)V",
            shift = Shift.AFTER)
      })
  private void thoriumExtractEnd(CallbackInfo unusedCi) {
    FrameProfiler.end(FrameProfiler.Phase.PREPARE);
  }

  @Inject(
      method = {"renderFrame"},
      at = {
        @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render()V")
      })
  private void thoriumRenderStart(CallbackInfo unusedCi) {
    FrameProfiler.begin(FrameProfiler.Phase.RENDER);
  }

  @Inject(
      method = {"renderFrame"},
      at = {
        @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;render()V",
            shift = Shift.AFTER)
      })
  private void thoriumRenderEnd(CallbackInfo unusedCi) {
    FrameProfiler.end(FrameProfiler.Phase.RENDER);
    FrameProfiler.begin(FrameProfiler.Phase.PRESENT);
  }

  @Inject(
      method = {"renderFrame"},
      at = {
        @At(
            value = "INVOKE",
            target = "Lcom/mojang/renderpearl/api/device/GpuSurface;present()V",
            shift = Shift.AFTER)
      })
  private void thoriumPresentEnd(CallbackInfo unusedCi) {
    FrameProfiler.end(FrameProfiler.Phase.PRESENT);
    long now = System.nanoTime();
    FrameProfiler.endFrame(now);
    TerrainTuner.INSTANCE.onFrame(now);
    PartCosts.INSTANCE.onFrame(now);
  }
}
