package dev.thorium.mixin.misc;

import com.mojang.blaze3d.opengl.GlSurface;
import com.mojang.blaze3d.systems.GpuSurface.Configuration;
import com.mojang.blaze3d.systems.GpuSurface.PresentMode;
import dev.thorium.gpu.MacCheck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({GlSurface.class})
public class GlSurfaceMixin {
   @Inject(
      method = {"configure"},
      at = {@At("TAIL")}
   )
   private void thorium$swapInterval(Configuration config, CallbackInfo ci) {
      MacCheck.afterSwapInterval(config.presentMode() == PresentMode.FIFO);
   }
}
