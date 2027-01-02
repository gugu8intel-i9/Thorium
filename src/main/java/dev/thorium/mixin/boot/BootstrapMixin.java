package dev.thorium.mixin.boot;

import dev.thorium.boot.BlockShapes;
import net.minecraft.server.Bootstrap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Bootstrap.class)
class BootstrapMixin {
  @Inject(
      method = "bootStrap",
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/world/level/block/FireBlock;bootStrap()V",
              shift = At.Shift.AFTER))
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static void thoriumOtherShapes(CallbackInfo unusedCi) {
    BlockShapes.finish();
  }
}
