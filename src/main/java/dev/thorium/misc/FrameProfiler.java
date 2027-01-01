package dev.thorium.misc;

import java.util.EnumMap;
import java.util.Map;

/** How long the processor takes for a frame and its phases, evened out over many frames. */
public final class FrameProfiler {
  private static final double SMOOTHING = 0.05;
  private static final double NANOS_PER_MS = 1.0E6;
  private static final Map<Phase, Timer> TIMERS = new EnumMap<>(Phase.class);
  private static long lastFrame;
  private static double averageFrame;

  /** WORLD is part of RENDER, and TERRAIN of WORLD. */
  public enum Phase {
    TICK,
    PREPARE,
    WORLD,
    TERRAIN,
    RENDER,
    PRESENT
  }

  static {
    for (Phase phase : Phase.values()) {
      TIMERS.put(phase, new Timer());
    }
  }

  private static final class Timer {
    private long started;
    private long nanos;
    private double average;
  }

  private FrameProfiler() {}

  /** A part of the frame starts. */
  public static void begin(Phase phase) {
    TIMERS.get(phase).started = System.nanoTime();
  }

  /** A part of the frame is over. */
  public static void end(Phase phase) {
    Timer timer = TIMERS.get(phase);
    if (timer.started != 0L) {
      timer.nanos += System.nanoTime() - timer.started;
      timer.started = 0L;
    }
  }

  /** The frame is over; {@code now} is when. */
  public static void endFrame(long now) {
    if (lastFrame != 0L) {
      averageFrame = GpuTimes.smooth(averageFrame, (double) (now - lastFrame), SMOOTHING);
    }
    lastFrame = now;
    for (Timer timer : TIMERS.values()) {
      timer.average = GpuTimes.smooth(timer.average, (double) timer.nanos, SMOOTHING);
      timer.nanos = 0L;
    }
  }

  static double ms(Phase phase) {
    return TIMERS.get(phase).average / NANOS_PER_MS;
  }

  /** How long a frame takes lately. */
  public static double frameMs() {
    return averageFrame / NANOS_PER_MS;
  }
}
