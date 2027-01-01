package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.client.Box;
import dev.thorium.client.Features;
import dev.thorium.client.Glass;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Glass behind the line you type in. */
@Mixin(ChatScreen.class)
public class ChatInputGlassMixin {
  private static final int INSET = 4;
  private static final int RADIUS = 5;

  @Shadow protected EditBox input;

  /** Keeps what you type clear of the rounded edge. */
  @Inject(method = "init", at = @At("TAIL"))
  private void thoriumInset(CallbackInfo unusedCi) {
    if (Features.GLASS_BARS.chat()) {
      this.input.setX(this.input.getX() + INSET);
      this.input.setWidth(this.input.getWidth() - 2 * INSET);
    }
  }

  @WrapOperation(
      method = "extractRenderState",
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
    if (Features.GLASS_BARS.chat() && colour >>> 24 != 0) {
      Box box = new Box(left, top, right - left, bottom - top);
      Glass.pane(g, box, RADIUS, Features.GLASS_BARS.tint.get());
    } else {
      original.call(g, left, top, right, bottom, colour);
    }
  }
}
