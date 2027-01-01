package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.thorium.client.Box;
import dev.thorium.client.GlassMenus;
import dev.thorium.client.GlassPanels;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Minecraft's own menus as glass: see {@link GlassMenus} and {@link GlassPanels}. */
@Mixin(GuiGraphicsExtractor.class)
class GlassMenusMixin {
  /** This class becomes part of Minecraft's, which the compiler can't know. */
  @Unique
  private static GuiGraphicsExtractor thoriumSelf(Object self) {
    return (GuiGraphicsExtractor) self;
  }

  @WrapMethod(
      method =
          "blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/"
              + "resources/Identifier;IIIII)V")
  void thoriumSprite(
      GuiPipeline pipeline,
      Identifier id,
      int x,
      int y,
      int width,
      int height,
      int colour,
      Operation<Void> original) {
    Box box = new Box(x, y, width, height);
    if (!GlassMenus.sprite(thoriumSelf(this), id, box, colour)) {
      original.call(pipeline, id, x, y, width, height, colour);
    }
  }

  @WrapMethod(
      method =
          "blit(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/"
              + "Identifier;IIFFIIIIIII)V")
  void thoriumPanel(
      GuiPipeline pipeline,
      Identifier id,
      int x,
      int y,
      float u,
      float v,
      int width,
      int height,
      int partWidth,
      int partHeight,
      int sheetWidth,
      int sheetHeight,
      int colour,
      Operation<Void> original) {
    Box box = new Box(x, y, width, height);
    GlassPanels.Part part = new GlassPanels.Part(u, v, sheetWidth, sheetHeight);
    if (!GlassPanels.draw(thoriumSelf(this), id, box, part)) {
      original.call(
          pipeline,
          id,
          x,
          y,
          u,
          v,
          width,
          height,
          partWidth,
          partHeight,
          sheetWidth,
          sheetHeight,
          colour);
    }
  }

  @ModifyVariable(
      method =
          "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V",
      at = @At("HEAD"),
      argsOnly = true,
      ordinal = 2)
  int thoriumLabel(int colour) {
    return GlassMenus.textColour(colour);
  }
}
