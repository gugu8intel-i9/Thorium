package dev.thorium.mixin.client;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a container's panel is on screen. */
@Mixin(AbstractContainerScreen.class)
public interface ContainerAccess {
   @Accessor("leftPos")
   int thoriumLeft();

   @Accessor("topPos")
   int thoriumTop();

   @Accessor("imageWidth")
   int thoriumWidth();

   @Accessor("imageHeight")
   int thoriumHeight();
}
