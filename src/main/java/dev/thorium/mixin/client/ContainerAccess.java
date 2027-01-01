package dev.thorium.mixin.client;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a container's panel is on screen. */
@Mixin(AbstractContainerScreen.class)
public interface ContainerAccess {
  /** The panel's left edge. */
  @Accessor("leftPos")
  int thoriumLeft();

  /** The panel's top edge. */
  @Accessor("topPos")
  int thoriumTop();

  /** The panel's width. */
  @Accessor("imageWidth")
  int thoriumWidth();

  /** The panel's height. */
  @Accessor("imageHeight")
  int thoriumHeight();
}
