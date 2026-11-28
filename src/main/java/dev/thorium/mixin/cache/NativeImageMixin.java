package dev.thorium.mixin.cache;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.platform.NativeImage.Format;
import dev.thorium.cache.AssetCaches;
import dev.thorium.cache.BlobCache;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import org.apache.commons.io.IOUtils;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({NativeImage.class})
public abstract class NativeImageMixin {
   @Inject(
      method = {"read(Lcom/mojang/blaze3d/platform/NativeImage$Format;Ljava/io/InputStream;)Lcom/mojang/blaze3d/platform/NativeImage;"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private static void thorium$cachedRead(@Nullable Format format, InputStream input, CallbackInfoReturnable<NativeImage> cir) throws IOException {
      if (AssetCaches.texturesEnabled()) {
         long start = System.nanoTime();
         ByteBuffer file = null;

         try {
            file = TextureUtil.readResource(input);
            byte[] bytes = new byte[file.remaining()];
            file.duplicate().get(bytes);
            int variant = format == null ? 0 : format.ordinal() + 1;
            String key = BlobCache.key(bytes, bytes.length, variant);
            BlobCache.Entry entry = AssetCaches.TEXTURES.get(key);
            if (entry == null) {
               NativeImage image = NativeImage.read(format, file);
               long size = (long)image.getWidth() * image.getHeight() * image.format().components();
               AssetCaches.TEXTURES
                  .put(key, new int[]{image.format().ordinal(), image.getWidth(), image.getHeight()}, MemoryUtil.memByteBuffer(image.getPointer(), (int)size));
               cir.setReturnValue(image);
               return;
            }

            Format f = Format.values()[entry.meta()[0]];
            NativeImage image = new NativeImage(f, entry.meta()[1], entry.meta()[2], false);
            ByteBuffer pixels = ByteBuffer.allocateDirect(entry.data().length).put(entry.data()).flip();
            MemoryUtil.memCopy(MemoryUtil.memAddress(pixels), image.getPointer(), entry.data().length);
            cir.setReturnValue(image);
         } finally {
            MemoryUtil.memFree(file);
            IOUtils.closeQuietly(input);
            AssetCaches.TEXTURES.nanos.addAndGet(System.nanoTime() - start);
         }
      }
   }
}
