package dev.thorium.mixin.cache;

import com.mojang.blaze3d.audio.SoundBuffer;
import dev.thorium.cache.AssetCaches;
import dev.thorium.cache.BlobCache;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletionException;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({SoundBufferLibrary.class})
public abstract class SoundBufferLibraryMixin {
   @Shadow
   @Final
   private ResourceProvider resourceManager;

   @Inject(
      method = {"lambda$getCompleteBuffer$1"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$cachedSound(Identifier location, CallbackInfoReturnable<SoundBuffer> cir) {
      if (AssetCaches.soundsEnabled()) {
         long start = System.nanoTime();

         try (InputStream is = this.resourceManager.open(location)) {
            byte[] ogg = is.readAllBytes();
            String key = BlobCache.key(ogg, ogg.length, 0);
            BlobCache.Entry entry = AssetCaches.SOUNDS.get(key);
            if (entry == null) {
               JOrbisAudioStream stream = new JOrbisAudioStream(new ByteArrayInputStream(ogg));

               try {
                  ByteBuffer pcm = stream.readAll();
                  AudioFormat format = stream.getFormat();
                  AssetCaches.SOUNDS.put(key, new int[]{(int)format.getSampleRate(), format.getChannels()}, pcm);
                  cir.setReturnValue(new SoundBuffer(pcm, format));
               } catch (Throwable var21) {
                  try {
                     stream.close();
                  } catch (Throwable var20) {
                     var21.addSuppressed(var20);
                  }

                  throw var21;
               }

               stream.close();
               return;
            }

            ByteBuffer pcm = ByteBuffer.allocateDirect(entry.data().length).put(entry.data()).flip();
            cir.setReturnValue(new SoundBuffer(pcm, new AudioFormat(entry.meta()[0], 16, entry.meta()[1], true, false)));
         } catch (IOException var23) {
            throw new CompletionException(var23);
         } finally {
            AssetCaches.SOUNDS.nanos.addAndGet(System.nanoTime() - start);
         }
      }
   }
}
