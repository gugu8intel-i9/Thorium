package dev.thorium.misc;

import dev.thorium.Thorium;
import dev.thorium.gpu.Gpu;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * "/thorium cost": what each part of the picture costs on this computer. Leaves out one part for
 * half a second, then draws everything for half a second, in turns. Works where the graphics driver
 * has no usable timers.
 */
public final class PartCosts {
  public static final PartCosts INSTANCE = new PartCosts();
  private static final long PHASE_NANOS = 500_000_000L;

  /** Frames still queued from the phase before don't count. */
  private static final long SETTLE_NANOS = 150_000_000L;

  private static final int ROUNDS = 4;

  /** What can be left out of the picture to see what it costs. */
  public enum Part {
    LAND("land"),
    WATER("water and glass"),
    SMOOTH_TEXTURES("smooth textures on land and water"),
    SKY("sky, sun and stars"),
    CLOUDS("clouds"),
    CREATURES("creatures, items and hand"),
    PARTICLES("particles and weather"),
    SCREEN("hotbar, text and crosshair"),
    HIDDEN("copying depth to find hidden chunks"),
    WINDOW("copying the picture to the window");

    private final String label;

    Part(String label) {
      this.label = label;
    }
  }

  private @Nullable Part skipped;
  private @Nullable Consumer<String> output;

  /** Even phases draw everything, odd ones leave a part out. */
  private int phase;

  private long phaseStart;
  private long lastFrame;
  private double sum;
  private int frames;
  private double before;
  private final List<Double> whole = new ArrayList<>();
  private final Map<Part, double[]> gains = new EnumMap<>(Part.class);

  private PartCosts() {
    for (Part part : Part.values()) {
      this.gains.put(part, new double[ROUNDS]);
    }
  }

  /** Whether this part is being left out right now. */
  public static boolean skips(Part part) {
    return INSTANCE.skipped == part;
  }

  /** Whether to leave out a draw of Minecraft's own, by the name of its pipeline. */
  public static boolean skipsPipeline(String name) {
    return INSTANCE.skipped != null
        && INSTANCE.skipped == partOf(name.substring(name.lastIndexOf('/') + 1));
  }

  static @Nullable Part partOf(String name) {
    if (name.contains("cloud")) {
      return Part.CLOUDS;
    } else if (name.contains("sky")
        || name.contains("celestial")
        || name.contains("star")
        || name.contains("sunrise")) {
      return Part.SKY;
    } else if (name.contains("particle") || name.contains("weather")) {
      return Part.PARTICLES;
    } else if (name.startsWith("gui")
        || name.contains("text")
        || name.contains("crosshair")
        || name.contains("vignette")) {
      return Part.SCREEN;
    } else {
      return name.contains("entity")
              || name.contains("item")
              || name.contains("armor")
              || name.contains("glint")
          ? Part.CREATURES
          : null;
    }
  }

  /** Whether it is measuring. */
  public boolean running() {
    return this.output != null;
  }

  boolean start(Consumer<String> output) {
    if (this.running() || Minecraft.getInstance().level == null) {
      return false;
    }
    this.output = output;
    this.whole.clear();
    this.begin(0, System.nanoTime());
    output.accept(
        "Thorium: measuring what each part costs ("
            + ROUNDS * Part.values().length
            + " s). Stand still; parts of the picture vanish in turns.");
    return true;
  }

  private void begin(int phase, long now) {
    this.phase = phase;
    this.phaseStart = now;
    this.sum = 0.0;
    this.frames = 0;
    this.skipped = phase % 2 != 0 ? Part.values()[phase / 2 % Part.values().length] : null;
  }

  /** Called after every frame. */
  public void onFrame(long now) {
    long interval = now - this.lastFrame;
    this.lastFrame = now;
    if (this.output != null) {
      if (Minecraft.getInstance().level == null) {
        this.stop();
      } else if (Minecraft.getInstance().isPaused() || !Minecraft.getInstance().isWindowActive()) {
        this.begin(this.phase, now);
      } else if (now - this.phaseStart >= SETTLE_NANOS && interval < PHASE_NANOS) {
        this.sum += interval / 1.0E6;
        this.frames++;
        if (now - this.phaseStart >= PHASE_NANOS && this.frames >= 3) {
          this.endPhase(this.sum / this.frames, now);
        }
      }
    }
  }

  private void endPhase(double ms, long now) {
    int parts = Part.values().length;
    int index = this.phase / 2;
    if (this.phase % 2 != 0) {
      this.gains.get(Part.values()[index % parts])[index / parts] = this.before / 2.0 - ms;
    } else {
      this.whole.add(ms);
      if (this.phase > 0) {
        this.gains.get(Part.values()[(index - 1) % parts])[(index - 1) / parts] += ms / 2.0;
      }

      this.before = ms;
    }

    if (this.phase == 2 * parts * ROUNDS) {
      this.report();
      this.stop();
    } else {
      this.begin(this.phase + 1, now);
    }
  }

  private void stop() {
    this.output = null;
    this.skipped = null;
  }

  private void report() {
    double all = this.whole.stream().mapToDouble(d -> d).average().orElse(0.0);
    Gpu gpu = Gpu.get();
    this.say(
        String.format(
            Locale.ROOT,
            "Thorium: a whole frame takes %.1f ms (%.0f FPS) at %dx%d, %s",
            all,
            1000.0 / all,
            Minecraft.getInstance().getWindow().getWidth(),
            Minecraft.getInstance().getWindow().getHeight(),
            gpu == null ? "unknown card" : gpu.renderer()));
    Part[] order = Part.values();
    Arrays.sort(order, (a, b) -> Double.compare(this.mean(b), this.mean(a)));

    for (Part part : order) {
      double[] g = this.gains.get(part);
      double spread =
          (Arrays.stream(g).max().orElse(0.0) - Arrays.stream(g).min().orElse(0.0)) / 2.0;
      this.say(
          String.format(Locale.ROOT, "%6.1f ms  %s (+-%.1f)", this.mean(part), part.label, spread));
    }

    if (Minecraft.getInstance().options.enableVsync().get()) {
      this.say("VSync is on, which hides most of this: turn it off and run it again.");
    }
  }

  private double mean(Part part) {
    return Arrays.stream(this.gains.get(part)).average().orElse(0.0);
  }

  private void say(String line) {
    Thorium.LOGGER.info("[cost] {}", line);
    if (this.output != null) {
      this.output.accept(line);
    }
  }
}
