package dev.thorium.mixin.boot;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Transparency;
import dev.thorium.boot.NativeMips;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import net.minecraft.client.renderer.texture.MipmapStrategy;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MipmapGenerator.class)
class MipmapGeneratorMixin {
  @Inject(method = "generateMipLevels", at = @At("HEAD"), cancellable = true)
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static void thoriumInRust(
      Identifier name,
      NativeImage[] images,
      int level,
      MipmapStrategy strategy,
      float bias,
      Transparency transparency,
      CallbackInfoReturnable<NativeImage[]> cir) {
    if (NativeMips.canDo(images, level)) {
      MipmapStrategy auto =
          transparency.hasTransparent() ? MipmapStrategy.CUTOUT : MipmapStrategy.MEAN;
      NativeMips mips = new NativeMips(strategy == MipmapStrategy.AUTO ? auto : strategy, bias);
      cir.setReturnValue(mips.make(images[0], level, !name.getPath().startsWith("item/")));
    }
  }
}
