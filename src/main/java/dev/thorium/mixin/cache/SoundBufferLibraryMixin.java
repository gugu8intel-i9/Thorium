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
import org.spongepowered.asm.mixin.Unique;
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
   private void thoriumCachedSound(Identifier location, CallbackInfoReturnable<SoundBuffer> cir) {
      if (!AssetCaches.soundsEnabled()) {
         return;
      }
      long start = System.nanoTime();
      try (InputStream in = this.resourceManager.open(location)) {
         cir.setReturnValue(thoriumDecode(in.readAllBytes()));
      } catch (IOException e) {
         throw new CompletionException(e);
      } finally {
         AssetCaches.SOUNDS.nanos.addAndGet(System.nanoTime() - start);
      }
   }

   @Unique
   private static SoundBuffer thoriumDecode(byte[] ogg) throws IOException {
      String key = BlobCache.key(ogg, ogg.length, 0);
      BlobCache.Entry entry = AssetCaches.SOUNDS.get(key);
      if (entry != null) {
         ByteBuffer pcm = ByteBuffer.allocateDirect(entry.data().length).put(entry.data()).flip();
         return new SoundBuffer(pcm, new AudioFormat(entry.meta()[0], Short.SIZE, entry.meta()[1], true, false));
      }
      try (JOrbisAudioStream stream = new JOrbisAudioStream(new ByteArrayInputStream(ogg))) {
         ByteBuffer pcm = stream.readAll();
         AudioFormat format = stream.getFormat();
         AssetCaches.SOUNDS.put(key, new int[]{(int)format.getSampleRate(), format.getChannels()}, pcm);
         return new SoundBuffer(pcm, format);
      }
   }
}
