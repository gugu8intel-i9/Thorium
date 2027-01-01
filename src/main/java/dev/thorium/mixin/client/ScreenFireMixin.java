package dev.thorium.mixin.client;

import dev.thorium.client.Features;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ScreenEffectRenderer.class)
class ScreenFireMixin {
  @ModifyArg(
      method = "lambda$submitFire$0",
      at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;translate(FFF)Lorg/joml/Matrix4f;"),
      index = 1)
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static float thoriumLower(float y) {
    return Features.LOW_FIRE.on() ? y - Features.LOW_FIRE.lower.get() / 100.0F : y;
  }
}
