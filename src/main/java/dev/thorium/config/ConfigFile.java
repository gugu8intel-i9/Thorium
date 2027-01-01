package dev.thorium.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.thorium.Thorium;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Reads and writes the file the settings are kept in. */
final class ConfigFile {
  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
  private static final Path FOLDER = FabricLoader.getInstance().getConfigDir();
  private static final Path PATH = FOLDER.resolve("thorium.json");
  private static final int CURRENT_VERSION = 10;
  private static final int MOST_BLOCKS = 512;
  private static final int MOST_PIXELS = 16;
  private static final int MOST_FPS = 1000;

  private ConfigFile() {}

  /** What can't be read falls back to defaults. */
  static ThoriumConfig read() {
    ThoriumConfig config = parse();
    migrate(config);
    sanitize(config);
    write(config);
    return config;
  }

  private static ThoriumConfig parse() {
    if (Files.exists(PATH)) {
      try (Reader reader = Files.newBufferedReader(PATH)) {
        ThoriumConfig read = GSON.fromJson(reader, ThoriumConfig.class);
        if (read != null) {
          return read;
        }
      } catch (IOException | JsonParseException e) {
        Thorium.LOGGER.warn("Could not read {}, using defaults", PATH, e);
      }
    }
    return new ThoriumConfig();
  }

  static void write(ThoriumConfig config) {
    try {
      Files.createDirectories(FOLDER);
      try (Writer writer = Files.newBufferedWriter(PATH)) {
        GSON.toJson(config, writer);
      }
    } catch (IOException e) {
      Thorium.LOGGER.warn("Could not write {}", PATH, e);
    }
  }

  static void migrate(ThoriumConfig config) {
    if (config.configVersion < 5 && config.ramCacheMegabytes == 1024) {
      config.ramCacheMegabytes = 0;
    }
    // 6.1: merged faces on the macOS path change what the tune should pick.
    if (config.configVersion < 10) {
      config.terrainVariant = "";
      config.tunedRenderer = "";
    }
    config.configVersion = CURRENT_VERSION;
  }

  static void sanitize(ThoriumConfig config) {
    config.blockEntityDistance = Math.clamp(config.blockEntityDistance, 0, MOST_BLOCKS);
    config.particleDistance = Math.clamp(config.particleDistance, 0, MOST_BLOCKS);
    config.detailDistance = Math.clamp(config.detailDistance, 0, MOST_BLOCKS);
    config.lodDistance = Math.clamp(config.lodDistance, 0, MOST_BLOCKS);
    config.entityLodPixels = Math.clamp(config.entityLodPixels, 0, MOST_PIXELS);
    config.unfocusedFps = Math.clamp(config.unfocusedFps, 0, MOST_FPS);
  }
}
