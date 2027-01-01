package dev.thorium.render;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.gpu.Gpu;
import dev.thorium.misc.GpuTimes;
import dev.thorium.misc.PartCosts;
import dev.thorium.world.SectionManager;
import dev.thorium.world.ThoriumWorld;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/** Times the ways of drawing terrain on this computer, and keeps the fastest. */
public final class TerrainTuner {
  public static final TerrainTuner INSTANCE = new TerrainTuner();
  private static final long SECOND = 1_000_000_000L;
  private static final double NANOS_PER_MS = 1.0E6;
  private static final long AUTO_DELAY = 20 * SECOND;
  private static final long AUTO_DEADLINE = 90 * SECOND;
  private static final long REBUILD = 40 * SECOND;
  private static final long SETTLE = 3 * SECOND / 2;
  private static final long SETTLE_PAIR = SECOND / 2;
  private static final long MEASURE = 2 * SECOND;
  private static final long MEASURE_PAIR = 6 * SECOND / 5;
  private static final int BUSY_BUILDS = 300;
  private static final int MOST_SAMPLES = 4096;

  /** Saved results from fewer kinds of checks than this are measured again. */
  private static final int CHECKS = 2;

  private final double[] samples = new double[MOST_SAMPLES];
  private int sampleCount;
  private @Nullable VariantSearch search;
  private @Nullable OcclusionTrial occlusion;
  private Consumer<String> output = line -> {};
  private long worldSince;
  private long phaseStart;
  private long lastFrame;
  private boolean measuring;
  private boolean rebuilding;
  private boolean gpuTimed;
  private boolean autoChecked;
  private List<String> lastTable = List.of();

  private TerrainTuner() {}

  /** Whether it is measuring. */
  public boolean running() {
    return this.search != null;
  }

  /** What the last tuning measured, line by line. */
  public List<String> lastTable() {
    return List.copyOf(this.lastTable);
  }

  /** Uses what an earlier tuning found, if it was for this graphics card. */
  public void applySaved(TerrainPipeline pipeline) {
    ThoriumConfig config = ThoriumConfig.get();
    if (!config.terrainVariant.isBlank() && renderer().equals(config.tunedRenderer)) {
      pipeline.setVariant(TerrainVariant.decode(config.terrainVariant));
    }
  }

  /** Starts tuning and reports to the player, or returns false if that isn't possible now. */
  public boolean start(Consumer<String> listener) {
    TerrainPipeline pipeline = ThoriumWorld.INSTANCE.pipeline().orElse(null);
    if (pipeline == null || this.running() || PartCosts.INSTANCE.running()) {
      return false;
    }
    this.output = listener;
    if (pipeline.gpuCullingActive()) {
      this.say("Thorium: this GPU draws terrain itself (tier A); nothing to tune.");
      return false;
    }
    TerrainVariant first = pipeline.variant().complete(pipeline.tier());
    this.search = new VariantSearch(first, pipeline.tier() == DrawTier.C);
    this.apply(pipeline, first);
    this.nextPhase(System.nanoTime());
    this.say("Thorium: tuning terrain drawing (about a minute). Stand still for best results.");
    return true;
  }

  /** Called after every frame. */
  public void onFrame(long now) {
    final long interval = this.lastFrame == 0L ? 0L : now - this.lastFrame;
    this.lastFrame = now;
    TerrainPipeline pipeline = ThoriumWorld.INSTANCE.pipeline().orElse(null);
    if (Minecraft.getInstance().level == null || pipeline == null) {
      this.leave();
      return;
    }
    if (this.worldSince == 0L) {
      this.worldSince = now;
    }
    if (this.search == null) {
      this.maybeAutoStart(now, pipeline);
    } else if (Minecraft.getInstance().isPaused() || !Minecraft.getInstance().isWindowActive()) {
      this.nextPhase(now);
    } else if (this.rebuilding) {
      this.awaitRebuild(now);
    } else if (!this.measuring) {
      this.settle(now, pipeline);
    } else {
      this.measure(now, interval, pipeline);
    }
  }

  private void leave() {
    this.worldSince = 0L;
    this.autoChecked = false;
    this.search = null;
    if (this.occlusion != null) {
      this.occlusion = null;
      OcclusionTrial.abandon();
    }
  }

  private void nextPhase(long now) {
    this.phaseStart = now;
    this.measuring = false;
  }

  private void awaitRebuild(long now) {
    SectionManager manager = ThoriumWorld.INSTANCE.manager().orElse(null);
    boolean done =
        manager != null
            && manager.activeBuilds() == 0
            && ThoriumWorld.INSTANCE.visibleSections().stream().allMatch(section -> section.built);
    if (done || now - this.phaseStart > REBUILD) {
      this.rebuilding = false;
      this.phaseStart = now;
    }
  }

  private boolean shortPhases() {
    return this.occlusion == null && this.search != null && this.search.inPairs();
  }

  private void settle(long now, TerrainPipeline pipeline) {
    if (now - this.phaseStart < (this.shortPhases() ? SETTLE_PAIR : SETTLE)) {
      return;
    }
    this.measuring = true;
    this.phaseStart = now;
    this.sampleCount = 0;
    // Drivers that need plain vertices also get timers wrong; whole frames are what the player
    // feels. So are they for hiding, which costs processor time and saves drawing.
    this.gpuTimed =
        this.occlusion == null
            && pipeline.tier() != DrawTier.C
            && GpuTimes.available()
            && !GpuTimes.byWaiting();
    pipeline.takeDrawNanos();
  }

  private void measure(long now, long interval, TerrainPipeline pipeline) {
    double sample = interval / NANOS_PER_MS;
    if (this.gpuTimed) {
      double processor = pipeline.takeDrawNanos() / NANOS_PER_MS;
      sample = Math.max(GpuTimes.terrainMs(), processor);
    }
    if (this.sampleCount < MOST_SAMPLES) {
      this.samples[this.sampleCount] = sample;
      this.sampleCount++;
    }
    if (now - this.phaseStart >= (this.shortPhases() ? MEASURE_PAIR : MEASURE)) {
      this.nextPhase(now);
      this.report(pipeline, this.median());
    }
  }

  private void report(TerrainPipeline pipeline, double ms) {
    ThoriumConfig config = ThoriumConfig.get();
    if (this.occlusion != null) {
      if (this.occlusion.report(ms)) {
        this.finish(pipeline);
      }
      return;
    }
    this.search.report(ms);
    TerrainVariant next = this.search.current();
    if (next != null) {
      this.apply(pipeline, next);
    } else if (config.sectionOcclusion || config.entityOcclusion) {
      this.apply(pipeline, this.search.best());
      this.occlusion = new OcclusionTrial();
    } else {
      this.finish(pipeline);
    }
  }

  private void maybeAutoStart(long now, TerrainPipeline pipeline) {
    ThoriumConfig config = ThoriumConfig.get();
    SectionManager manager = ThoriumWorld.INSTANCE.manager().orElse(null);
    long inWorld = now - this.worldSince;
    if (this.autoChecked
        || !config.autoTune
        || manager == null
        || inWorld < AUTO_DELAY
        || PartCosts.INSTANCE.running()) {
      return;
    }
    if (manager.activeBuilds() > BUSY_BUILDS && inWorld < AUTO_DEADLINE) {
      return;
    }
    this.autoChecked = true;
    boolean known = renderer().equals(config.tunedRenderer) && config.tunedChecks >= CHECKS;
    if (!known && !pipeline.gpuCullingActive()) {
      this.start(line -> {});
    }
  }

  private void apply(TerrainPipeline pipeline, TerrainVariant variant) {
    if (pipeline.setVariant(variant)) {
      ThoriumWorld.INSTANCE.reset(Minecraft.getInstance().level, Minecraft.getInstance().options);
      this.rebuilding = true;
    }
  }

  private void finish(TerrainPipeline pipeline) {
    final TerrainVariant best = this.search.best();
    this.lastTable = this.search.table();
    this.lastTable.forEach(this::say);
    if (this.occlusion != null) {
      this.occlusion.table().forEach(this::say);
    }
    this.search = null;
    this.occlusion = null;
    this.apply(pipeline, best);
    ThoriumConfig config = ThoriumConfig.get();
    config.terrainVariant = best.encode();
    config.tunedRenderer = renderer();
    config.tunedChecks = CHECKS;
    ThoriumConfig.save();
    String hiding = config.rasterOcclusion ? ", hiding by depth drawn on the processor" : "";
    if (!config.occlusionPays) {
      hiding = ", no hiding behind terrain";
    }
    this.say("Thorium: using " + best.describe() + hiding + ".");
  }

  private void say(String line) {
    Thorium.LOGGER.info("[tune] {}", line);
    this.output.accept(line);
  }

  private static String renderer() {
    Gpu gpu = Gpu.get();
    return gpu == null ? "" : gpu.renderer();
  }

  private double median() {
    double[] sorted = Arrays.copyOf(this.samples, this.sampleCount);
    Arrays.sort(sorted);
    int middle = sorted.length / 2;
    return sorted.length % 2 == 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2.0;
  }
}
