package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.client.ZoomState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
  @Shadow @Final private Minecraft minecraft;

  @WrapOperation(
      method = "turnPlayer",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
  private void thoriumSlowWhileZoomed(
      LocalPlayer player, double x, double y, Operation<Void> turn) {
    double slow = ZoomState.mouse();
    turn.call(player, x * slow, y * slow);
  }

  @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
  private void thoriumScrollZoom(long unusedWindow, double unusedX, double y, CallbackInfo ci) {
    if (this.minecraft.gui.screen() == null
        && this.minecraft.gui.overlay() == null
        && ZoomState.scroll(y)) {
      ci.cancel();
    }
  }
}
