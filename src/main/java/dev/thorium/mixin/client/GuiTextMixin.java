package dev.thorium.mixin.client;

import dev.thorium.client.Lettering;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Keeps text sharp where the screen is drawn smaller or larger, such as the F3 screen. */
@Mixin(GuiTextRenderState.class)
class GuiTextMixin {
  @Shadow @Final public Matrix3x2fc pose;

  @ModifyArg(
      method = "ensurePrepared",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/gui/Font;prepareText("
                      + "Lnet/minecraft/util/FormattedCharSequence;FFIZZI)"
                      + "Lnet/minecraft/client/gui/Font$PreparedText;"))
  FormattedCharSequence thoriumSharp(FormattedCharSequence text) {
    return Lettering.sharp(text, this.pose.m00());
  }
}
