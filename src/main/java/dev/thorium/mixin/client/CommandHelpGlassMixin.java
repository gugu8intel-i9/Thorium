package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.client.Box;
import dev.thorium.client.Features;
import dev.thorium.client.Glass;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.CommandSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Glass behind a command's help and error lines. */
@Mixin(CommandSuggestions.class)
public class CommandHelpGlassMixin {
  private static final int SIDE = 3;
  private static final int RADIUS = 5;

  @WrapOperation(
      method = "extractUsage",
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
  private void thoriumGlass(
      GuiGraphicsExtractor g,
      int left,
      int top,
      int right,
      int bottom,
      int colour,
      Operation<Void> original) {
    if (Features.GLASS_BARS.chat()) {
      Box box = new Box(left, top, right - left, bottom - top).grow(SIDE, 0);
      Glass.pane(g, box, RADIUS, Features.GLASS_BARS.tint.get());
    } else {
      original.call(g, left, top, right, bottom, colour);
    }
  }
}
