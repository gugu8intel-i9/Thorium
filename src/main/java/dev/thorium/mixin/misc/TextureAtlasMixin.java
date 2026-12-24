package dev.thorium.mixin.misc;

import dev.thorium.render.SpriteAnimation;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextureAtlas.class)
public class TextureAtlasMixin {
   @Shadow
   @Final
   private Identifier location;

   @Inject(method = "cycleAnimationFrames", at = @At("HEAD"))
   private void thorium$begin(CallbackInfo ci) {
      SpriteAnimation.beginTick(TextureAtlas.LOCATION_BLOCKS.equals(this.location));
   }

   @Inject(method = "cycleAnimationFrames", at = @At("RETURN"))
   private void thorium$end(CallbackInfo ci) {
      SpriteAnimation.endTick();
   }
}
