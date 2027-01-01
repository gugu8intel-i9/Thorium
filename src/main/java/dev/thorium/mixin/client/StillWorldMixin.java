package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.thorium.client.StillWorld;
import net.minecraft.client.renderer.GameRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Leaves the world out of most frames while Thorium's menu is open. */
@Mixin(GameRenderer.class)
class StillWorldMixin {
  @ModifyExpressionValue(
      method = "extract",
      at =
          @At(
              value = "FIELD",
              target = "Lnet/minecraft/client/renderer/state/GameRenderState;shouldRenderLevel:Z",
              opcode = Opcodes.GETFIELD,
              ordinal = 0))
  boolean thoriumPrepareWorld(boolean wanted) {
    return !StillWorld.skipNext() && wanted;
  }

  @ModifyExpressionValue(
      method = "render",
      at =
          @At(
              value = "FIELD",
              target = "Lnet/minecraft/client/renderer/state/GameRenderState;shouldRenderLevel:Z",
              opcode = Opcodes.GETFIELD,
              ordinal = 2))
  boolean thoriumDrawWorld(boolean wanted) {
    return !StillWorld.skipping() && wanted;
  }

  @Inject(
      method = "render",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
  void thoriumBeforeMenu(CallbackInfo unusedCi) {
    StillWorld.beforeMenu();
  }
}
