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
   private int thoriumSeen;

   @Inject(method = "createAnimationState", at = @At("RETURN"))
   private void thoriumOwn(CallbackInfoReturnable<SpriteContents.AnimationState> cir) {
      if (cir.getReturnValue() != null) {
         ((SpriteAnimation.Owned)cir.getReturnValue()).thoriumSetSprite((SpriteContents)(Object)this);
      }
   }

   @Override
   public int thoriumLastSeen() {
      return this.thoriumSeen;
   }

   @Override
   public void thoriumSee(int frame) {
      this.thoriumSeen = frame;
   }
}
