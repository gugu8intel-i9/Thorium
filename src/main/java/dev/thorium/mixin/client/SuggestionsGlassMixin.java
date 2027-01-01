package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.thorium.client.Box;
import dev.thorium.client.Features;
import dev.thorium.client.Glass;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Glass behind the list of commands, in place of its dark rows. */
@Mixin(targets = "net.minecraft.client.gui.components.CommandSuggestions$SuggestionsList")
public class SuggestionsGlassMixin {
  private static final int WHITE = 0xFFFFFFFF;
  private static final int SIDE = 3;
  private static final int RADIUS = 5;

  @Shadow @Final private Rect2i rect;

  @Inject(method = "extractRenderState", at = @At("HEAD"))
  private void thoriumPane(CallbackInfo unusedCi, @Local(argsOnly = true) GuiGraphicsExtractor g) {
    if (Features.GLASS_BARS.chat()) {
      Box list =
          new Box(
              this.rect.getX(),
              this.rect.getY() - 1,
              this.rect.getWidth(),
              this.rect.getHeight() + 1);
      Glass.pane(g, list.grow(SIDE, 1), RADIUS, Features.GLASS_BARS.tint.get());
    }
  }

  /** The white dots that say there is more to scroll to are drawn the same way; those stay. */
  @WrapOperation(
      method = "extractRenderState",
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
  private void thoriumRows(
      GuiGraphicsExtractor g,
      int left,
      int top,
      int right,
      int bottom,
      int colour,
      Operation<Void> original) {
    if (colour == WHITE || !Features.GLASS_BARS.chat()) {
      original.call(g, left, top, right, bottom, colour);
    }
  }
}
