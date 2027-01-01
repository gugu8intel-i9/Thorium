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
   private SpriteContents thoriumSprite;
   /** Its picture in the texture sheet is behind the animation. */
   @Unique
   private boolean thoriumBehind;
   @Unique
   private boolean thoriumHold;
   @Unique
   private int thoriumDrawnFrame;

   @Override
   public void thoriumSetSprite(SpriteContents sprite) {
      this.thoriumSprite = sprite;
   }

   @Shadow
   public abstract boolean needsToDraw();

   @Inject(method = "tick", at = @At("RETURN"))
   private void thoriumPace(CallbackInfo ci) {
      this.thoriumHold = false;
      if (!SpriteAnimation.active() || this.thoriumSprite == null) {
         return;
      }
      boolean changed = this.needsToDraw() || this.thoriumBehind;
      if (!changed) {
         return;
      }
      if (this.thoriumDrawnFrame != SpriteAnimation.frame() && SpriteAnimation.due(this.thoriumSprite)) {
         this.thoriumDrawnFrame = SpriteAnimation.frame();
         this.thoriumBehind = false;
         this.isDirty = true;
      } else {
         this.thoriumBehind = true;
         this.thoriumHold = true;
      }
   }

   @Inject(method = "needsToDraw", at = @At("HEAD"), cancellable = true)
   private void thoriumHold(CallbackInfoReturnable<Boolean> cir) {
      if (this.thoriumHold) {
         cir.setReturnValue(false);
      }
   }
}
