package dev.thorium.boot;

import com.mojang.blaze3d.platform.NativeImage;
import dev.thorium.mixin.boot.PixelsAccessor;
import dev.thorium.nativebridge.BootFunctions;
import dev.thorium.nativebridge.NativeCore;
import java.util.Arrays;
import java.util.stream.IntStream;
import net.minecraft.client.renderer.texture.MipmapStrategy;

/** Lets Rust make the smaller copies of a texture. */
public record NativeMips(MipmapStrategy strategy, float bias) {
  /** Whether Rust can: for a plain image with no copies yet, of at least a pixel at each size. */
  public static boolean canDo(NativeImage[] images, int level) {
    return images.length == 1
        && images[0].format() == NativeImage.Format.RGBA
        && Math.min(images[0].getWidth(), images[0].getHeight()) >> level > 0
        && NativeCore.get() != null;
  }

  /** Returns all sizes; {@code clean} also fixes the colors of see-through pixels. */
  public NativeImage[] make(NativeImage full, int level, boolean clean) {
    NativeImage[] all =
        IntStream.rangeClosed(0, level)
            .mapToObj(i ->
                i == 0 ? full : new NativeImage(full.getWidth() >> i, full.getHeight() >> i, false))
            .toArray(NativeImage[]::new);
    long[] pixels =
        Arrays.stream(all)
            .mapToLong(image -> ((PixelsAccessor) (Object) image).thoriumPixels())
            .toArray();
    BootFunctions.mips(
        pixels,
        new BootFunctions.Texture(full.getWidth(), full.getHeight(), number(), this.bias, clean));
    return all;
  }

  /** What Rust calls the strategy. */
  private int number() {
    return switch (this.strategy) {
      case AUTO, MEAN -> 0;
      case CUTOUT -> 1;
      case STRICT_CUTOUT -> 2;
      case DARK_CUTOUT -> 3;
    };
  }
}
