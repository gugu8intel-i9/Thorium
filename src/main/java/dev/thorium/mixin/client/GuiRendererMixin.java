package dev.thorium.mixin.client;

import dev.thorium.client.GlassBlur;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The blur behind glass is made when the world is finished and the interface isn't drawn yet. */
@Mixin(GuiRenderer.class)
public class GuiRendererMixin {
  @Inject(
      method = "render",
      at =
          @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;prepare()V"))
  private void thoriumBlurBehindGlass(CallbackInfo unusedCi) {
    GlassBlur.blur();
  }
}
