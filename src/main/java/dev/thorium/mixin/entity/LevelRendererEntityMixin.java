package dev.thorium.mixin.entity;

import dev.thorium.cull.Culling;
import dev.thorium.misc.Benchmark;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public class LevelRendererEntityMixin {
  @Inject(method = "render", at = @At("RETURN"))
  private void thoriumEndFrame(CallbackInfo unusedCi) {
    Culling.endFrame();
    Benchmark.onFrame();
  }
}
