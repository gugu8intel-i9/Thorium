package dev.thorium.mixin.client;

import dev.thorium.client.Box;
import dev.thorium.client.GlassPanels;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * One pane of glass under a container's panel. The panel itself is drawn right after this, in one
 * or more parts.
 */
@Mixin(Screen.class)
public class ContainerGlassMixin {
  @Inject(method = "extractBackground", at = @At("TAIL"))
  private void thoriumPane(GuiGraphicsExtractor g, CallbackInfo unusedCi) {
    if ((Object) this instanceof AbstractContainerScreen<?> screen) {
      ContainerAccess at = (ContainerAccess) screen;
      GlassPanels.background(
          g, new Box(at.thoriumLeft(), at.thoriumTop(), at.thoriumWidth(), at.thoriumHeight()));
    }
  }
}
