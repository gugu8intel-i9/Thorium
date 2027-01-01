package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.client.CrosshairPainter;
import dev.thorium.client.Features;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Hud.class)
class HudCrosshairMixin {
  @WrapOperation(
      method = "extractCrosshair",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/"
                      + "minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;"
                      + "IIII)V",
              ordinal = 0))
  void thoriumCrosshair(
      GuiGraphicsExtractor g,
      GuiPipeline pipeline,
      Identifier sprite,
      int x,
      int y,
      int width,
      int height,
      Operation<Void> original) {
    if (Features.CROSSHAIR.on()) {
      CrosshairPainter.draw(g);
    } else {
      original.call(g, pipeline, sprite, x, y, width, height);
    }
  }
}
