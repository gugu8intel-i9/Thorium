package dev.thorium.mixin.client;

import dev.thorium.client.Lettering;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FontDescription;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Draws Minecraft's text in Thorium's letters. */
@Mixin(Font.class)
class FontMixin {
  @ModifyVariable(method = "getGlyphSource", at = @At("HEAD"), argsOnly = true)
  FontDescription thoriumLetters(FontDescription asked) {
    return Lettering.instead(asked);
  }
}
