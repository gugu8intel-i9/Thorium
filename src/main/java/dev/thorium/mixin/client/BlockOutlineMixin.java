package dev.thorium.mixin.client;

import dev.thorium.client.Features;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LevelRenderer.class)
public class BlockOutlineMixin {
   @ModifyVariable(method = "submitHitOutline", at = @At("HEAD"), argsOnly = true, ordinal = 0)
   private int thorium$colour(int colour) {
      return Features.OUTLINE.on() ? Features.OUTLINE.colour.get() : colour;
   }
}
