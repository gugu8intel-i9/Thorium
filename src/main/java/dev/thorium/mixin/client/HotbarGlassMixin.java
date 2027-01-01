package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.client.Features;
import dev.thorium.client.Glass;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Glass in place of the hotbar's own pictures; the items on top stay Minecraft's. */
@Mixin(Hud.class)
public class HotbarGlassMixin {
  @WrapOperation(
      method = "extractItemHotbar",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
  private void thoriumGlass(
      GuiGraphicsExtractor g,
      GuiPipeline pipeline,
      Identifier sprite,
      int x,
      int y,
      int width,
      int height,
      Operation<Void> original) {
    int tint = Features.GLASS_BARS.tint.get();
    switch (Features.GLASS_BARS.hotbar() ? sprite.getPath() : "") {
      case "hud/hotbar" -> Glass.pane(g, x, y, width, height - 1, 6, tint);
      case "hud/hotbar_selection" -> {
        Glass.flat(g, x + 2, y + 2, 20, 19, 5, 0x48FFFFFF);
        Glass.ring(g, x + 2, y + 2, 20, 19, 5, 0xB0FFFFFF);
      }
      case "hud/hotbar_offhand_left" -> Glass.pane(g, x, y + 1, 22, 21, 6, tint);
      case "hud/hotbar_offhand_right" -> Glass.pane(g, x + 7, y + 1, 22, 21, 6, tint);
      default -> original.call(g, pipeline, sprite, x, y, width, height);
    }
  }
}
