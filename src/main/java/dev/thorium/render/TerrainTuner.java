package dev.thorium.render;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.cull.HiZ;
import dev.thorium.gpu.Gpu;
import dev.thorium.misc.GpuTimes;
import dev.thorium.misc.PartCosts;
import dev.thorium.nativebridge.Tuning;
import dev.thorium.world.SectionManager;
import dev.thorium.world.ThoriumWorld;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;

/** Has the core time the ways of drawing terrain on this computer, and remembers the fastest. */
public final class TerrainTuner {
  public static final TerrainTuner INSTANCE = new TerrainTuner();
  private static final long SECOND = 1_000_000_000L;
  private static final long AUTO_DELAY = 20 * SECOND;
  private static final long AUTO_DEADLINE = 90 * SECOND;
  private static final int BUSY_BUILDS = 300;
  private static final double UNKNOWN = -1.0;

  /** Saved results from fewer kinds of checks than this are measured again. */
  private static final int CHECKS = 2;

  private Consumer<String> output = line -> {};
  private long worldSince;
  private boolean running;
  private boolean autoChecked;

  private TerrainTuner() {}

  /** Whether it is measuring. */
  public boolean running() {
    return this.running;
  }

  /** Uses what an earlier tuning found, if it was for this graphics card. */
  public static void applySaved() {
    ThoriumConfig config = ThoriumConfig.get();
    boolean known = renderer().equals(config.tunedRenderer);
    Tuning.restore(known ? config.terrainVariant : "");
  }

  /** Starts tuning and reports to the player, or returns false if that isn't possible now. */
  public boolean start(Consumer<String> listener) {
    if (ThoriumWorld.INSTANCE.pipeline().isEmpty()
        || this.running
        || PartCosts.INSTANCE.running()) {
      return false;
    }
    this.output = listener;
    this.running = true;
    Tuning.start(System.nanoTime());
    return true;
  }

  /** Called after every frame. */
  public void onFrame(long now) {
    if (Minecraft.getInstance().level == null || ThoriumWorld.INSTANCE.pipeline().isEmpty()) {
      this.leave();
      return;
    }
    if (this.worldSince == 0L) {
      this.worldSince = now;
    }
    if (this.running) {
      this.step(now);
    } else {
      this.maybeAutoStart(now);
    }
  }

  private void leave() {
    this.worldSince = 0L;
    this.autoChecked = false;
    if (this.running) {
      Tuning.stop();
      this.follow(Tuning.frame(0L, true, false, UNKNOWN));
    }
  }

  private void step(long now) {
    ThoriumConfig config = ThoriumConfig.get();
    boolean held = Minecraft.getInstance().isPaused() || !Minecraft.getInstance().isWindowActive();
    boolean timed = GpuTimes.available() && !GpuTimes.byWaiting();
    Tuning.Step step =
        Tuning.frame(
            now,
            held,
            config.sectionOcclusion || config.entityOcclusion,
            timed ? GpuTimes.terrainMs() : UNKNOWN);
    this.follow(step);
    Tuning.read(Tuning.Text.NEWS).lines().forEach(this::say);
    if (!step.running()) {
      config.terrainVariant = Tuning.read(Tuning.Text.SAVED);
      config.tunedRenderer = renderer();
      config.tunedChecks = CHECKS;
      ThoriumConfig.save();
    }
  }

  private void follow(Tuning.Step step) {
    this.running = step.running();
    if (step.hiding() != null) {
      ThoriumConfig.get().occlusionPays = step.hiding() != Tuning.Hiding.OFF;
      ThoriumConfig.get().rasterOcclusion = step.hiding() == Tuning.Hiding.PROCESSOR;
      HiZ.INSTANCE.reset();
    }
    if (step.rebuild() && Minecraft.getInstance().level != null) {
      ThoriumWorld.INSTANCE.reset(Minecraft.getInstance().level, Minecraft.getInstance().options);
    }
  }

  private void maybeAutoStart(long now) {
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
    if (manager.stats().activeBuilds() > BUSY_BUILDS && inWorld < AUTO_DEADLINE) {
      return;
    }
    this.autoChecked = true;
    boolean known = renderer().equals(config.tunedRenderer) && config.tunedChecks >= CHECKS;
    if (!known) {
      this.start(line -> {});
    }
  }

  private void say(String line) {
    Thorium.LOGGER.info("[tune] {}", line);
    this.output.accept(line);
  }

  /** What the last tuning measured, line by line. */
  public static List<String> lastTable() {
    return Tuning.read(Tuning.Text.TABLE).lines().toList();
  }

  private static String renderer() {
    Gpu gpu = Gpu.get();
    return gpu == null ? "" : gpu.renderer();
  }
}
