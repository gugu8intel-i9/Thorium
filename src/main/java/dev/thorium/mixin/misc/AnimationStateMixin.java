package dev.thorium.mixin.misc;

import dev.thorium.render.SpriteAnimation;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SpriteContents.AnimationState.class)
public abstract class AnimationStateMixin implements SpriteAnimation.Owned {
   @Shadow
   private boolean isDirty;
   @Unique
   private SpriteContents thorium$sprite;
   /** Its picture in the texture sheet is behind the animation. */
   @Unique
   private boolean thorium$behind;
   @Unique
   private boolean thorium$hold;
   @Unique
   private int thorium$drawnFrame;

   @Override
   public void thorium$setSprite(SpriteContents sprite) {
      this.thorium$sprite = sprite;
   }

   @Shadow
   public abstract boolean needsToDraw();

   @Inject(method = "tick", at = @At("RETURN"))
   private void thorium$pace(CallbackInfo ci) {
      this.thorium$hold = false;
      if (!SpriteAnimation.active() || this.thorium$sprite == null) {
         return;
      }
      boolean changed = this.needsToDraw() || this.thorium$behind;
      if (!changed) {
         return;
      }
      if (this.thorium$drawnFrame != SpriteAnimation.frame() && SpriteAnimation.due(this.thorium$sprite)) {
         this.thorium$drawnFrame = SpriteAnimation.frame();
         this.thorium$behind = false;
         this.isDirty = true;
      } else {
         this.thorium$behind = true;
         this.thorium$hold = true;
      }
   }

   @Inject(method = "needsToDraw", at = @At("HEAD"), cancellable = true)
   private void thorium$hold(CallbackInfoReturnable<Boolean> cir) {
      if (this.thorium$hold) {
         cir.setReturnValue(false);
      }
   }
}
