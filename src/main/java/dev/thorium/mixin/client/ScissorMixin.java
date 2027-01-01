package dev.thorium.mixin.client;

import dev.thorium.client.Glass;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps glass inside the same area as the rest of the interface, such as a scrolling list. */
@Mixin(targets = "net.minecraft.client.gui.GuiGraphicsExtractor$ScissorStack")
public abstract class ScissorMixin {
  @Shadow
  public abstract ScreenRectangle peek();

  @Inject(
      method = {"push", "pop"},
      at = @At("RETURN"))
  private void thoriumClip(CallbackInfo unusedCi) {
    Glass.clip(this.peek());
  }
}
