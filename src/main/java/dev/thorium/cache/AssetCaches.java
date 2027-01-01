package dev.thorium.cache;

import dev.thorium.config.ThoriumConfig;
import java.nio.file.Path;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;

public final class AssetCaches {
   private static final Path ROOT = FabricLoader.getInstance().getConfigDir().resolve("thorium-cache");
   public static final BlobCache SOUNDS = new BlobCache(ROOT.resolve("sounds"));

   private AssetCaches() {
   }

   public static boolean soundsEnabled() {
      return ThoriumConfig.get().soundOptimiser;
   }

   public static String summary() {
      return String.format(
         Locale.ROOT,
         "sound cache %d hits / %d misses (%.0f ms)",
         SOUNDS.hits.get(),
         SOUNDS.misses.get(),
         SOUNDS.nanos.get() / 1000000.0
      );
   }

   static {
      SOUNDS.mergePending();
   }
}
