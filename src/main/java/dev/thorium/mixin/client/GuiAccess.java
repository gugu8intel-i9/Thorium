package dev.thorium.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets Thorium add its own shapes to the interface. */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiAccess {
  /** Everything the interface will draw this frame. */
  @Accessor("guiRenderState")
  GuiRenderState thoriumState();
}
