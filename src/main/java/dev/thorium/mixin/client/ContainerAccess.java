package dev.thorium.mixin.client;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a container's panel is on screen. */
@Mixin(AbstractContainerScreen.class)
public interface ContainerAccess {
   @Accessor("leftPos")
   int thorium$left();

   @Accessor("topPos")
   int thorium$top();

   @Accessor("imageWidth")
   int thorium$width();

   @Accessor("imageHeight")
   int thorium$height();
}
