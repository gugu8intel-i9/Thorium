package dev.thorium.mixin.misc;

import dev.thorium.render.SpriteAnimation;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SpriteContents.class)
abstract class SpriteContentsMixin implements SpriteAnimation.Seen {
  @Override
  @Shadow
  public abstract Identifier name();

  @Unique private int thoriumSeen;

  @Inject(method = "createAnimationState", at = @At("RETURN"))
  void thoriumOwn(CallbackInfoReturnable<SpriteContents.AnimationState> cir) {
    if (cir.getReturnValue() instanceof SpriteAnimation.Owned animation) {
      animation.thoriumSetSprite(this);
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
