package dev.thorium.cache;

import dev.thorium.config.ThoriumConfig;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class AssetCaches {
  private static final Path ROOT =
      FabricLoader.getInstance().getConfigDir().resolve("thorium-cache");
  public static final BlobCache SOUNDS = new BlobCache(ROOT.resolve("sounds"));

  private AssetCaches() {}

  public static boolean soundsEnabled() {
    return ThoriumConfig.get().soundOptimiser;
  }

  static {
    SOUNDS.mergePending();
  }
}
