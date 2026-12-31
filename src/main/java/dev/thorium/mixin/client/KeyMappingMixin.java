package dev.thorium.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.thorium.client.Clicks;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyMapping.class)
public class KeyMappingMixin {
   /** Every press while playing comes through here, however short. */
   @Inject(method = "click", at = @At("HEAD"))
   private static void thorium$count(InputConstants.Key key, CallbackInfo ci) {
      Minecraft mc = Minecraft.getInstance();
      if (KeyMappingHelper.getBoundKeyOf(mc.options.keyAttack).equals(key)) {
         Clicks.LEFT.press();
      } else if (KeyMappingHelper.getBoundKeyOf(mc.options.keyUse).equals(key)) {
         Clicks.RIGHT.press();
      }
   }
}
