package dev.thorium.mixin.misc;

import dev.thorium.render.SpriteAnimation;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SpriteContents.class)
public class SpriteContentsMixin implements SpriteAnimation.Seen {
   @Unique
   private int thorium$seen;

   @Inject(method = "createAnimationState", at = @At("RETURN"))
   private void thorium$own(CallbackInfoReturnable<SpriteContents.AnimationState> cir) {
      if (cir.getReturnValue() != null) {
         ((SpriteAnimation.Owned)cir.getReturnValue()).thorium$setSprite((SpriteContents)(Object)this);
      }
   }

   @Override
   public int thorium$lastSeen() {
      return this.thorium$seen;
   }

   @Override
   public void thorium$see(int frame) {
      this.thorium$seen = frame;
   }
}
