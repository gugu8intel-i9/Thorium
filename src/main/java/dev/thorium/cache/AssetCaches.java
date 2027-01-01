package dev.thorium.cache;

import dev.thorium.config.ThoriumConfig;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** The caches for the game's own files. */
public final class AssetCaches {
  private static final Path ROOT =
      FabricLoader.getInstance().getConfigDir().resolve("thorium-cache");
  public static final BlobCache SOUNDS = new BlobCache(ROOT.resolve("sounds"));

  private AssetCaches() {}

  /** Whether unpacked sounds are kept on disk. */
  public static boolean soundsEnabled() {
    return ThoriumConfig.get().soundOptimiser;
  }

  static {
    SOUNDS.mergePending();
  }
}
