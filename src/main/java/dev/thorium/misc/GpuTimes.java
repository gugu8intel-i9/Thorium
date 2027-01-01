package dev.thorium.misc;

import dev.thorium.gpu.Gpu;

/** How long the graphics card takes for a frame and its parts, evened out over many frames. */
public final class GpuTimes {
  private static final int SLOTS = 20;
  private static final int WAITED_SLOT = 19;
  private static final int MOST_FRAMES = 8;
  private static final int CALL_KINDS = 5;
  private static final double SMOOTHING = 0.05;

  /** Frames timed by waiting are rare, so each counts for more. */
  private static final double RARE_SMOOTHING = 0.3;

  private static final double[] RESULTS = new double[MOST_FRAMES * SLOTS];
  private static final double[] PART_MS = new double[SLOTS];
  private static final double[] CALL_MS = new double[CALL_KINDS];
  private static final double[] CALL_SAMPLE = new double[CALL_KINDS];
  private static double frameMs;
  private static double waitedMs;
  private static boolean byWaiting;
  private static boolean available;

  private GpuTimes() {}

  static void readCalls(Gpu gpu) {
    gpu.cpuTimings(CALL_SAMPLE);
    for (int i = 0; i < CALL_KINDS; i++) {
      CALL_MS[i] = smooth(CALL_MS[i], CALL_SAMPLE[i], SMOOTHING);
    }
  }

  /** Starts timing a frame, and takes in the times of earlier ones that are ready by now. */
  static void beginFrame(Gpu gpu) {
    int finished = gpu.profilerBeginFrame(RESULTS);
    if (finished < 0) {
      byWaiting = true;
      finished = -finished;
      waitedMs = smooth(waitedMs, RESULTS[WAITED_SLOT], RARE_SMOOTHING);
      RESULTS[WAITED_SLOT] = 0.0;
    }
    for (int frame = 0; frame < finished; frame++) {
      readFrame(frame * SLOTS);
    }
  }

  private static void readFrame(int start) {
    double smoothing = byWaiting ? RARE_SMOOTHING : SMOOTHING;
    double total = RESULTS[start];
    double named = 0.0;
    for (int slot = 1; slot < SLOTS; slot++) {
      named += RESULTS[start + slot];
      PART_MS[slot] = smooth(PART_MS[slot], RESULTS[start + slot], smoothing);
    }
    PART_MS[0] = smooth(PART_MS[0], Math.max(0.0, total - named), smoothing);
    frameMs = smooth(frameMs, total, smoothing);
    available |= total > 0.0;
  }

  static double smooth(double current, double sample, double by) {
    return current == 0.0 ? sample : current + (sample - current) * by;
  }

  /** Whether the driver gives any times. */
  public static boolean available() {
    return available;
  }

  /**
   * The driver's timers stay empty, so some frames are timed by waiting for the card at each part.
   */
  public static boolean byWaiting() {
    return byWaiting;
  }

  static double frameMs() {
    return frameMs;
  }

  /** Timed by waiting: how long the processor had nothing to do but wait for the card. */
  static double waitedMs() {
    return waitedMs;
  }

  static double of(FramePart part) {
    return PART_MS[part.label()];
  }

  /** How long the graphics card takes for the terrain. */
  public static double terrainMs() {
    return of(FramePart.TERRAIN) + of(FramePart.WATER);
  }

  /** What Thorium's drawing calls take on the processor, by kind. */
  static double callMs(int kind) {
    return CALL_MS[kind];
  }
}
