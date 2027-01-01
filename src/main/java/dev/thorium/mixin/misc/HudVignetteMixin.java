package dev.thorium.mixin.misc;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.client.Features;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * In full daylight the vignette fades to nothing, yet Minecraft still blends it over the whole
 * screen.
 */
@Mixin(Hud.class)
class HudVignetteMixin {
  @WrapOperation(
      method = "extractVignette",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lnet/minecraft/"
                      + "client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIII)V"))
  void thoriumSkipInvisible(
      GuiGraphicsExtractor graphics,
      GuiPipeline pipeline,
      Identifier texture,
      int x,
      int y,
      float u,
      float v,
      int width,
      int height,
      int texWidth,
      int texHeight,
      int color,
      Operation<Void> original) {
    // A strength of 1 in 255 changes no pixel by more than one step.
    if ((color & 0xFEFEFE) != 0 && !(Features.CLEAN.on() && Features.CLEAN.vignette.get())) {
      original.call(
          graphics, pipeline, texture, x, y, u, v, width, height, texWidth, texHeight, color);
    }
  }
}
