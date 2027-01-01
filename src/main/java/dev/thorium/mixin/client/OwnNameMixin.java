package dev.thorium.mixin.client;

import dev.thorium.client.Features;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public class OwnNameMixin {
  /** The player picture in the inventory goes without a name. */
  @Inject(
      method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z",
      at = @At("HEAD"),
      cancellable = true)
  private void thoriumOwnName(
      LivingEntity entity, double unusedDistance, CallbackInfoReturnable<Boolean> cir) {
    if (Features.OWN_NAME.on()) {
      Minecraft mc = Minecraft.getInstance();
      if (entity.equals(mc.player)
          && !mc.gui.hud.isHidden()
          && !(mc.gui.screen() instanceof AbstractContainerScreen)) {
        cir.setReturnValue(true);
      }
    }
  }
}
