package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.thorium.client.Features;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(KeyboardInput.class)
public class KeyboardInputMixin {
  /** The seventh key read is sprint. */
  @ModifyExpressionValue(
      method = "tick",
      at =
          @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z", ordinal = 6))
  private boolean thoriumAlwaysSprint(boolean down) {
    return down || Features.SPRINT.on();
  }
}
