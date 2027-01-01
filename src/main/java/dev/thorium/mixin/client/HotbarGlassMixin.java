package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.client.Box;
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
class HotbarGlassMixin {
  private static final int RADIUS = 6;
  private static final int CHOSEN = 0x48FFFFFF;
  private static final int CHOSEN_EDGE = 0xB0FFFFFF;
  private static final Box OFFHAND = new Box(0, 1, 22, 21);

  @WrapOperation(
      method = "extractItemHotbar",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/"
                      + "minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;"
                      + "IIII)V"))
  void thoriumGlass(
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
      case "hud/hotbar" -> Glass.pane(g, new Box(x, y, width, height - 1), RADIUS, tint);
      case "hud/hotbar_selection" -> {
        Box slot = new Box(x + 2, y + 2, 20, 19);
        Glass.flat(g, slot, RADIUS - 1, CHOSEN);
        Glass.ring(g, slot, RADIUS - 1, CHOSEN_EDGE);
      }
      case "hud/hotbar_offhand_left" -> Glass.pane(g, OFFHAND.move(x, y), RADIUS, tint);
      case "hud/hotbar_offhand_right" -> Glass.pane(g, OFFHAND.move(x + 7, y), RADIUS, tint);
      default -> original.call(g, pipeline, sprite, x, y, width, height);
    }
  }
}
