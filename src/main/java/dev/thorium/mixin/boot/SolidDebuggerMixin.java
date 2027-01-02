package dev.thorium.mixin.boot;

import dev.thorium.boot.BlockShapes;
import net.minecraft.world.level.block.state.SolidDebugger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SolidDebugger.class)
class SolidDebuggerMixin {
  @Inject(method = "runAndDump", at = @At("HEAD"), cancellable = true)
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static void thoriumShapes(Runnable unusedTask, CallbackInfo ci) {
    BlockShapes.begin();
    ci.cancel();
  }
}
