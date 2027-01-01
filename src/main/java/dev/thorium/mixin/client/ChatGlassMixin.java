package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.thorium.client.Box;
import dev.thorium.client.ChatGlass;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** One pane of glass behind all the chat's lines, in place of a dark strip behind each. */
@Mixin(ChatComponent.class)
abstract class ChatGlassMixin {
  private static final String PICTURE =
      "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/"
          + "minecraft/client/gui/Font;ILnet/minecraft/client/gui/components/"
          + "ChatComponent$DisplayMode;Z)V";
  private static final String LINES =
      "extractRenderState(Lnet/minecraft/client/gui/components/"
          + "ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/"
          + "ChatComponent$DisplayMode;)V";
  private static final String FOR_EACH =
      "Lnet/minecraft/client/gui/components/ChatComponent;forEachLine(Lnet/"
          + "minecraft/client/gui/components/ChatComponent$AlphaCalculator;Lnet/"
          + "minecraft/client/gui/components/ChatComponent$LineConsumer;)I";

  @Unique private GuiGraphicsExtractor thoriumGraphics;

  @Shadow
  public abstract boolean isChatFocused();

  @Inject(method = PICTURE, at = @At("HEAD"))
  void thoriumBegin(
      CallbackInfo unusedCi,
      @Local(argsOnly = true) GuiGraphicsExtractor g,
      @Local(argsOnly = true) Font font) {
    this.thoriumGraphics = g;
    ChatGlass.begin(font, this.isChatFocused());
  }

  @Inject(method = PICTURE, at = @At("RETURN"))
  void thoriumEnd(CallbackInfo unusedCi) {
    ChatGlass.end();
  }

  @WrapOperation(
      method = "lambda$extractRenderState$1",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;"
                      + "fill(IIIII)V"))
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static void thoriumLine(
      @Coerce Object access,
      int left,
      int top,
      int right,
      int bottom,
      int colour,
      Operation<Void> original,
      @Local(argsOnly = true) GuiMessage.Line line) {
    if (ChatGlass.on()) {
      Box strip = new Box(left, top, right - left, bottom - top);
      ChatGlass.line(line.content(), strip, colour);
    } else {
      original.call(access, left, top, right, bottom, colour);
    }
  }

  @Inject(
      method = LINES,
      at = @At(value = "INVOKE", target = FOR_EACH, ordinal = 0, shift = At.Shift.AFTER))
  void thoriumPane(CallbackInfo unusedCi) {
    ChatGlass.draw(this.thoriumGraphics);
  }

  /**
   * Room for the glass's rounded edge at the side of the screen; where you can click moves along.
   */
  @ModifyConstant(method = "lambda$extractRenderState$0", constant = @Constant(floatValue = 4.0F))
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static float thoriumLeft(float left) {
    return ChatGlass.left(left);
  }
}
