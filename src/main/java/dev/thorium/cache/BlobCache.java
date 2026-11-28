package dev.thorium.cache;

import dev.thorium.Thorium;
import dev.thorium.nativebridge.NativeCore;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileChannel.MapMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.CRC32;
import java.util.zip.CRC32C;
import org.jspecify.annotations.Nullable;

public final class BlobCache {
   private static final int MAGIC = 1414021937;
   private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
      Thread thread = new Thread(r, "Thorium cache writer");
      thread.setDaemon(true);
      thread.setPriority(1);
      return thread;
   });
   private final Path dir;
   private final Path pack;
   public final AtomicLong hits = new AtomicLong();
   public final AtomicLong misses = new AtomicLong();
   public final AtomicLong nanos = new AtomicLong();
   @Nullable
   private Map<String, Long> index;
   @Nullable
   private MappedByteBuffer mapped;
   private final Set<String> pending = ConcurrentHashMap.newKeySet();

   public BlobCache(Path dir) {
      this.dir = dir;
      this.pack = dir.resolve("cache.pack");
   }

   public static String key(byte[] source, int length, int variant) {
      CRC32C a = new CRC32C();
      a.update(source, 0, length);
      CRC32 b = new CRC32();
      b.update(source, 0, length);
      return String.format("%08x%08x%x-%d", a.getValue(), b.getValue(), length, variant);
   }

   private synchronized Map<String, Long> index() {
      if (this.index != null) {
         return this.index;
      } else {
         Map<String, Long> map = new HashMap<>();
         if (Files.isRegularFile(this.pack)) {
            try (FileChannel channel = FileChannel.open(this.pack)) {
               this.mapped = channel.map(MapMode.READ_ONLY, 0L, channel.size());
               ByteBuffer b = this.mapped.duplicate().order(ByteOrder.BIG_ENDIAN);

               while (b.remaining() >= 8) {
                  int start = b.position();
                  if (b.getInt() != 1414021937) {
                     break;
                  }

                  int keyLength = b.getShort() & '\uffff';
                  if (b.remaining() < keyLength + 4) {
                     break;
                  }

                  byte[] keyBytes = new byte[keyLength];
                  b.get(keyBytes);
                  int bodyStart = b.position();
                  int metaCount = b.getInt();
                  if (metaCount < 0 || metaCount > 16 || b.remaining() < metaCount * 4 + 8) {
                     break;
                  }

                  b.position(b.position() + metaCount * 4);
                  b.getInt();
                  int packedLength = b.getInt();
                  if (packedLength < 0 || b.remaining() < packedLength) {
                     break;
                  }

                  b.position(b.position() + packedLength);
                  map.put(new String(keyBytes, StandardCharsets.UTF_8), (long)bodyStart << 32 | b.position() - bodyStart);
               }
            } catch (IOException var12) {
               Thorium.LOGGER.warn("Thorium cache {} unreadable, starting fresh", this.pack, var12);
               map.clear();
               this.mapped = null;
            }
         }

         this.index = map;
         return map;
      }
   }

   public BlobCache.@Nullable Entry get(String key) {
      NativeCore core = NativeCore.get();
      if (core == null) {
         return null;
      } else {
         Long location = this.index().get(key);
         if (location != null && this.mapped != null) {
            ByteBuffer b = this.mapped.duplicate().order(ByteOrder.BIG_ENDIAN);
            b.position((int)(location >>> 32));
            int[] meta = new int[b.getInt()];

            for (int i = 0; i < meta.length; i++) {
               meta[i] = b.getInt();
            }

            int rawLength = b.getInt();
            byte[] packed = new byte[b.getInt()];
            b.get(packed);
            byte[] raw = new byte[rawLength];
            if (core.lz4Decompress(packed, packed.length, raw) != rawLength) {
               return null;
            } else {
               this.hits.incrementAndGet();
               return new BlobCache.Entry(meta, raw);
            }
         } else {
            this.misses.incrementAndGet();
            return null;
         }
      }
   }

   public void put(String key, int[] meta, ByteBuffer data) {
      NativeCore core = NativeCore.get();
      if (core != null && !this.index().containsKey(key) && this.pending.add(key)) {
         byte[] raw = new byte[data.remaining()];
         data.duplicate().get(raw);
         WRITER.execute(() -> {
            try {
               byte[] packed = core.lz4Compress(raw, raw.length);
               if (packed == null) {
                  return;
               }

               byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
               ByteBuffer record = ByteBuffer.allocate(6 + keyBytes.length + 4 + meta.length * 4 + 8 + packed.length).order(ByteOrder.BIG_ENDIAN);
               record.putInt(1414021937).putShort((short)keyBytes.length).put(keyBytes).putInt(meta.length);

               for (int m : meta) {
                  record.putInt(m);
               }

               record.putInt(raw.length).putInt(packed.length).put(packed);
               Files.createDirectories(this.dir);

               try (OutputStream out = Files.newOutputStream(this.dir.resolve("cache.pack.new"), StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                  out.write(record.array());
               }
            } catch (IOException var14) {
               Thorium.LOGGER.debug("Thorium cache write failed for {}", key, var14);
            }
         });
      }
   }

   public void mergePending() {
      Path fresh = this.dir.resolve("cache.pack.new");
      if (Files.isRegularFile(fresh)) {
         try {
            try (OutputStream out = Files.newOutputStream(this.pack, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
               Files.copy(fresh, out);
            }

            Files.delete(fresh);
         } catch (IOException var7) {
            Thorium.LOGGER.warn("Thorium cache merge failed", var7);
         }
      }
   }

   public record Entry(int[] meta, byte[] data) {
   }
}
