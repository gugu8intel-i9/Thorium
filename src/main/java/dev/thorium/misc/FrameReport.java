package dev.thorium.misc;

import dev.thorium.gpu.MacCheck;
import dev.thorium.misc.FrameProfiler.Phase;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What {@link FrameProfiler} and {@link GpuTimes} found, in words. */
public final class FrameReport {
  private static final double F3_SECONDS = 2.0;
  private static final double WORTH_SHOWING = 0.05;
  private static final double FILLS_FRAME = 0.85;
  private static final double BUSY = 0.7;
  private static final double WAITS_LONG = 0.35;
  private static final double LOGIC_HEAVY = 0.4;
  private static final double MS_PER_SECOND = 1000.0;
  private static final String CARD = "graphics card";
  private static final String PROCESSOR = "processor";

  private FrameReport() {}

  /** The costliest parts of the frame on the graphics card. */
  private static Stream<String> costliest() {
    return Arrays.stream(FramePart.values())
        .filter(part -> GpuTimes.of(part) >= WORTH_SHOWING)
        .sorted(Comparator.comparingDouble(GpuTimes::of).reversed())
        .map(part -> String.format(Locale.ROOT, "%s %.1f", part.title(), GpuTimes.of(part)));
  }

  /** The costliest parts for F3, empty when the driver gives no times. */
  public static String topParts(int count) {
    if (!GpuTimes.available()) {
      return "";
    }
    String title = GpuTimes.byWaiting() ? "GPU ms (approx): " : "GPU ms: ";
    return title + costliest().limit(count).collect(Collectors.joining(", "));
  }

  static String graphicsCard() {
    if (!GpuTimes.available()) {
      return "GPU timing unavailable on this driver (see the CPU breakdown below)";
    }
    double frame = FrameProfiler.frameMs();
    return String.format(
        Locale.ROOT,
        "frame %.2f ms (%.0f fps) | GPU %.2f ms: %s | %s",
        frame,
        frame > 0.0 ? MS_PER_SECOND / frame : 0.0,
        GpuTimes.frameMs(),
        costliest().collect(Collectors.joining(", ")),
        GpuTimes.frameMs() >= frame * FILLS_FRAME
            ? "GPU-bound: lower render distance helps"
            : "CPU-bound: fewer entities/chunks or a lower render distance helps");
  }

  static String drawingCalls() {
    return String.format(
        Locale.ROOT,
        "Inside Thorium's GL calls (CPU ms): state %.2f, chunk list %.2f, draws %.2f,"
            + " uploads %.2f, depth copy %.2f",
        GpuTimes.callMs(0),
        GpuTimes.callMs(1),
        GpuTimes.callMs(2),
        GpuTimes.callMs(3),
        GpuTimes.callMs(4));
  }

  static String processor() {
    double tick = FrameProfiler.ms(Phase.TICK);
    double prepare = FrameProfiler.ms(Phase.PREPARE);
    double render = FrameProfiler.ms(Phase.RENDER);
    double world = FrameProfiler.ms(Phase.WORLD);
    double present = FrameProfiler.ms(Phase.PRESENT);
    return String.format(
        Locale.ROOT,
        "CPU per frame %.2f ms: game tick %.2f, prepare frame %.2f, world %.2f"
            + " (Thorium terrain %.2f), HUD %.2f, present/driver wait %.2f, other %.2f",
        FrameProfiler.frameMs(),
        tick,
        prepare,
        world,
        FrameProfiler.ms(Phase.TERRAIN),
        Math.max(0.0, render - world),
        present,
        Math.max(0.0, FrameProfiler.frameMs() - tick - prepare - render - present));
  }

  static String tips() {
    double frame = FrameProfiler.frameMs();
    boolean cardFillsFrame =
        GpuTimes.available() && !GpuTimes.byWaiting() && GpuTimes.frameMs() >= frame * FILLS_FRAME;
    if (cardFillsFrame || FrameProfiler.ms(Phase.PRESENT) > frame * WAITS_LONG) {
      return "Tip: the graphics card is the limit. Clouds Fast or Off, Biome Blend off and a lower"
          + " render distance save the most here.";
    }
    double logic = FrameProfiler.ms(Phase.TICK) + FrameProfiler.ms(Phase.PREPARE);
    return logic > frame * LOGIC_HEAVY
        ? "Tip: game logic and entities are the limit. Lower Entity Distance and Simulation"
            + " Distance, and fewer mobs in view."
        : "";
  }

  /**
   * One line for F3: what a frame costs the processor and the graphics card, and which of them sets
   * the frame rate. Short, answer first: the other column covers the end of a long line.
   */
  public static String limitLine() {
    GpuProfiler.SECTIONS.timeFor(F3_SECONDS);
    double logic = FrameProfiler.ms(Phase.TICK) + FrameProfiler.ms(Phase.PREPARE);
    double processor = logic + FrameProfiler.ms(Phase.RENDER);
    double card = GpuTimes.frameMs();
    if (GpuTimes.byWaiting()) {
      // These times hold both the processor's drawing work and the card's.
      processor = card - GpuTimes.waitedMs() + logic;
      card = GpuTimes.waitedMs();
    }
    return String.format(
        Locale.ROOT,
        "Limit: %s (frame %.1f ms, CPU %.1f, GPU %s)%s",
        limit(processor, card),
        FrameProfiler.frameMs(),
        processor,
        GpuTimes.available() ? String.format(Locale.ROOT, "%.1f", card) : "?",
        MacCheck.vsyncNote());
  }

  private static String limit(double processor, double card) {
    double frame = FrameProfiler.frameMs();
    String busier = card >= processor ? CARD : PROCESSOR;
    if (!GpuTimes.available()) {
      return processor >= frame * FILLS_FRAME ? PROCESSOR : "graphics card or vsync";
    }
    if (GpuTimes.byWaiting()) {
      // Together well under a frame: something else waits.
      return processor + card < frame * BUSY ? "frame limit or vsync" : busier;
    }
    if (card >= frame * FILLS_FRAME) {
      return CARD;
    }
    // Neither may fill the frame alone, but with too little idle for a frame limit, it's the
    // busier.
    return Math.max(card, processor) >= frame * BUSY ? busier : "frame limit or vsync";
  }
}
