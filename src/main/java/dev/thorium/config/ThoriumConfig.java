package dev.thorium.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import com.sun.management.OperatingSystemMXBean;
import dev.thorium.Thorium;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** The settings, kept in {@code config/thorium.json}. */
public final class ThoriumConfig {
  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
  private static final Path PATH =
      FabricLoader.getInstance().getConfigDir().resolve("thorium.json");
  private static ThoriumConfig instance = new ThoriumConfig();
  public boolean terrainRenderer = true;
  public boolean faceCulling = true;
  public boolean gpuCulling = true;
  public String forceTier = "";
  public boolean sectionOcclusion = true;
  public boolean entityOcclusion = true;

  /**
   * Set by the auto-tune: whether hiding things behind terrain saves more than it costs on this
   * machine.
   */
  public boolean occlusionPays = true;

  public int blockEntityDistance = 64;
  public int particleDistance = 48;

  /**
   * Small plants (grass, flowers, crops) are not drawn beyond this many blocks; 0 draws them
   * everywhere.
   */
  public int detailDistance = 64;

  /**
   * Chunks further than this many blocks get a simpler mesh (flat shading, merged faces, outer
   * leaves only); 0 is off.
   */
  public int lodDistance = 48;

  /** Skip leaf faces buried two leaf blocks deep inside tree tops. */
  public boolean smartLeaves = true;

  /** Animated textures out of view are updated only now and then. */
  public boolean animateVisibleOnly = true;

  public int entityLodPixels = 2;
  int configVersion;
  static final int CURRENT_VERSION = 10;
  public boolean fastTextureFiltering = true;

  /**
   * Finds hidden chunks with a small depth picture drawn on the processor, not one read back from
   * the graphics card. Set by the tuner.
   */
  public boolean rasterOcclusion;

  /** Which set of checks the last tuning ran; an older one is repeated once. */
  public int tunedChecks;

  @SerializedName("ramCacheMB")
  int ramCacheMegabytes;

  @SerializedName("vramBudgetMB")
  public int vramBudgetMegabytes;

  public boolean fastRedstone = true;
  public boolean latencyControl = true;
  public boolean nativeCore = true;
  public boolean soundOptimiser = true;
  public int pingTargetMs = 40;
  public int unfocusedFps = 30;
  public String terrainVariant = "";
  public String tunedRenderer = "";
  public boolean autoTune = true;
  boolean noErrorContext = true;
  private static boolean loaded;

  /** The settings in use, read from disk the first time. */
  public static ThoriumConfig get() {
    if (!loaded) {
      load();
    }

    return instance;
  }

  /** Reads the file again; what can't be read falls back to defaults. */
  public static synchronized void load() {
    loaded = true;
    if (Files.exists(PATH)) {
      try (Reader reader = Files.newBufferedReader(PATH)) {
        ThoriumConfig read = GSON.fromJson(reader, ThoriumConfig.class);
        if (read != null) {
          instance = read;
        }
      } catch (IOException | JsonParseException e) {
        Thorium.LOGGER.warn("Could not read {}, using defaults", PATH, e);
      }
    }

    instance.sanitize();
    save();
  }

  /** Writes the settings to disk. */
  public static void save() {
    try {
      Files.createDirectories(PATH.getParent());

      try (Writer writer = Files.newBufferedWriter(PATH)) {
        GSON.toJson(instance, writer);
      }
    } catch (IOException e) {
      Thorium.LOGGER.warn("Could not write {}", PATH, e);
    }
  }

  /** How much memory finished meshes may take; an eighth of it all unless chosen. */
  public long ramCacheBytes() {
    if (this.ramCacheMegabytes != 0) {
      return Math.max(0, this.ramCacheMegabytes) * 1024L * 1024L;
    }

    long total = 8589934592L;
    if (ManagementFactory.getOperatingSystemMXBean() instanceof OperatingSystemMXBean os) {
      total = os.getTotalMemorySize();
    }

    return Math.clamp(total / 8L, 536870912L, 4294967296L);
  }

  void migrate() {
    if (this.configVersion < 5 && this.ramCacheMegabytes == 1024) {
      this.ramCacheMegabytes = 0;
    }

    // 6.1: merged faces on the macOS path change what the tune should pick.
    if (this.configVersion < 10) {
      this.terrainVariant = "";
      this.tunedRenderer = "";
    }

    this.configVersion = CURRENT_VERSION;
  }

  private void sanitize() {
    this.migrate();
    this.blockEntityDistance = Math.clamp((long) this.blockEntityDistance, 0, 512);
    this.particleDistance = Math.clamp((long) this.particleDistance, 0, 512);
    this.detailDistance = Math.clamp((long) this.detailDistance, 0, 512);
    this.lodDistance = Math.clamp((long) this.lodDistance, 0, 512);
    this.entityLodPixels = Math.clamp((long) this.entityLodPixels, 0, 16);
    this.unfocusedFps = Math.clamp((long) this.unfocusedFps, 0, 1000);
  }
}
