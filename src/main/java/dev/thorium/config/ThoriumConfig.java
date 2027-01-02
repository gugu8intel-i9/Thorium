package dev.thorium.config;

import com.google.gson.annotations.SerializedName;
import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;

/** The settings, kept in {@code config/thorium.json}. */
public final class ThoriumConfig {
  private static final ThoriumConfig INSTANCE = ConfigFile.read();
  public boolean terrainRenderer = true;
  public boolean faceCulling = true;
  public boolean gpuCulling = true;
  public String forceTier = "";
  public boolean sectionOcclusion = true;
  public boolean entityOcclusion = true;
  public boolean entityFaceCulling = true;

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
  public boolean smoothFrames = true;
  public boolean keepStillLand = true;
  public boolean nativeCore = true;
  public boolean soundOptimiser = true;
  public int pingTargetMs = 40;
  public int unfocusedFps = 30;
  public String terrainVariant = "";
  public String tunedRenderer = "";
  public boolean autoTune = true;
  public boolean noErrorContext = true;

  /** The settings in use, read from disk the first time. */
  public static ThoriumConfig get() {
    return INSTANCE;
  }

  /** Writes the settings to disk. */
  public static void save() {
    ConfigFile.write(INSTANCE);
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
}
