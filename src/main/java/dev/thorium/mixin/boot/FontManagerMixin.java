package dev.thorium.mixin.boot;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.ints.IntConsumer;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.client.gui.font.FontManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FontManager.class)
class FontManagerMixin {
  /** Minecraft looks up every character of every font here, only to have them ready. */
  @WrapOperation(
      method = "finalizeProviderLoading",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lit/unimi/dsi/fastutil/ints/IntSet;"
                      + "forEach(Lit/unimi/dsi/fastutil/ints/IntConsumer;)V",
              remap = false))
  void thoriumWhenNeeded(
      IntSet unusedGlyphs, IntConsumer unusedLookUp, Operation<Void> unusedOriginal) {
    // They are looked up when text needs them.
  }
}
