package dev.thorium.mixin.client;

import dev.thorium.client.GlassMenus;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pop-ups in the corner have dark text made for a light background. */
@Mixin(ToastManager.class)
public class ToastGlassMixin {
   @Inject(method = "extractRenderState", at = @At("HEAD"))
   private void thorium$begin(CallbackInfo ci) {
      GlassMenus.drawingToasts(true);
   }

   @Inject(method = "extractRenderState", at = @At("RETURN"))
   private void thorium$end(CallbackInfo ci) {
      GlassMenus.drawingToasts(false);
   }
}
