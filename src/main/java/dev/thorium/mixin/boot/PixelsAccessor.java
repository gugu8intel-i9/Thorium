package dev.thorium.mixin.boot;

import com.mojang.blaze3d.platform.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where an image is in memory. */
@Mixin(NativeImage.class)
public interface PixelsAccessor {
  /** The address, or 0 once it is closed. */
  @Accessor("pixels")
  long thoriumPixels();
}
