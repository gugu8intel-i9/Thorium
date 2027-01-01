package dev.thorium.net;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Locale;

/**
 * Asks the server for chunks as fast as the connection can take them without making the ping worse.
 * Queued chunks delay everything else, so the rate grows while the queue is empty and shrinks when
 * one builds up.
 */
public final class ChunkPacer {
  public static final ChunkPacer INSTANCE = new ChunkPacer();
  public static final long WINDOW_MS = 500L;
  private static final double DEFAULT_TARGET_MS = 40.0;
  private static final double LEAST_TARGET_MS = 10.0;
  private static final double MOST_TARGET_MS = 500.0;
  private static final double MS_PER_SECOND = 1000.0;

  /** How strongly the rate answers to the queue, and new sizes to the average. */
  private static final double GAIN = 0.2;

  private static final double START_CAP = 2.0;
  private static final double LEAST_CAP = 0.05;
  private static final double MOST_CAP = 64.0;
  private static final int CLEAR_WINDOWS_TO_GROW = 3;
  private static final double GROWTH = 1.4;

  /** How far above the connection's known speed the rate may grow. */
  private static final double ABOVE_LINE = 1.25;

  private static final int RECENT = 4;
  private static final int LINE_HISTORY = 60;
  private static final double FULL_TPS = 20.0;
  private static final long TPS_WINDOW_MS = 5000L;
  private static final long LEAST_TPS_MS = 2000L;

  /** Keeps rounding on the server's side from losing a chunk. */
  private static final double ROUND_UP = 1.0001;

  private final Totals[] recent = new Totals[RECENT];

  /** The download speed of windows in which the connection was the limit. */
  private final double[] lineSpeeds = new double[LINE_HISTORY];

  private final Deque<ServerTime> serverTimes = new ArrayDeque<>();
  private double targetMs = DEFAULT_TARGET_MS;
  private Totals last = Totals.NONE;
  private int window;
  private double bytesPerChunk = Double.NaN;
  private double downloadRate;
  private double cap = START_CAP;
  private boolean enabled;
  private float lastVanilla = Float.NaN;
  private double ditherError;
  private int clearWindows;
  private double tps = FULL_TPS;

  /** What has arrived up to a moment, or during a while. */
  public record Totals(long ms, long bytes, long chunks) {
    private static final Totals NONE = new Totals(0L, 0L, 0L);

    private Totals plus(Totals other) {
      return new Totals(this.ms + other.ms, this.bytes + other.bytes, this.chunks + other.chunks);
    }

    private Totals minus(Totals other) {
      return new Totals(this.ms - other.ms, this.bytes - other.bytes, this.chunks - other.chunks);
    }

    private double bytesPerSecond() {
      return this.bytes * MS_PER_SECOND / this.ms;
    }
  }

  private record ServerTime(long gameTime, long ms) {}

  ChunkPacer() {
    Arrays.fill(this.recent, Totals.NONE);
  }

  public synchronized void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public synchronized void setTargetMs(double targetMs) {
    this.targetMs = Math.clamp(targetMs, LEAST_TARGET_MS, MOST_TARGET_MS);
  }

  /** Called every window with the totals so far and how long data waits in the connection. */
  public synchronized void onWindow(Totals now, double queueDelayMs) {
    Totals before = this.last;
    if (before.equals(Totals.NONE)) {
      this.last = now;
      return;
    }
    Totals arrived = now.minus(before);
    if (arrived.ms <= 0L) {
      return;
    }
    this.last = now;
    this.downloadRate = arrived.bytesPerSecond();
    this.noteChunkSize(arrived);
    int slot = this.window;
    this.window++;
    this.recent[slot % RECENT] = arrived;
    Totals sum = Totals.NONE;
    for (Totals part : this.recent) {
      sum = sum.plus(part);
    }
    if (sum.chunks != 0L && !Double.isNaN(this.bytesPerChunk)) {
      boolean full = queueDelayMs >= this.targetMs / 2.0;
      this.lineSpeeds[slot % LINE_HISTORY] = full ? this.downloadRate : 0.0;
      this.cap = Math.clamp(this.nextCap(sum, queueDelayMs), LEAST_CAP, MOST_CAP);
    }
  }

  private void noteChunkSize(Totals arrived) {
    if (arrived.chunks >= 2L) {
      double size = (double) arrived.bytes / arrived.chunks;
      this.bytesPerChunk =
          Double.isNaN(this.bytesPerChunk)
              ? size
              : this.bytesPerChunk + (size - this.bytesPerChunk) * GAIN;
    }
  }

  private double nextCap(Totals sum, double queueDelayMs) {
    this.clearWindows = queueDelayMs < this.targetMs / 4.0 ? this.clearWindows + 1 : 0;
    if (this.clearWindows < CLEAR_WINDOWS_TO_GROW) {
      double off = (this.targetMs - queueDelayMs) / this.targetMs;
      return Math.clamp(1.0 + GAIN * off, 0.5, 1.5) * this.chunksPerTick(sum.bytesPerSecond());
    }
    double grown = this.cap * GROWTH;
    double line = Arrays.stream(this.lineSpeeds).max().orElse(0.0);
    return line > 0.0
        ? Math.min(grown, Math.max(this.cap, ABOVE_LINE * this.chunksPerTick(line)))
        : grown;
  }

  private double chunksPerTick(double bytesPerSecond) {
    return bytesPerSecond / this.bytesPerChunk / this.tps;
  }

  /** Takes the server's clock, which shows whether it keeps up. */
  public synchronized void onServerTime(long gameTime, long now) {
    ServerTime newest = this.serverTimes.peekLast();
    if (newest != null && newest.gameTime == gameTime) {
      return;
    }
    this.serverTimes.addLast(new ServerTime(gameTime, now));
    while (this.serverTimes.size() > 2 && now - this.serverTimes.getFirst().ms > TPS_WINDOW_MS) {
      this.serverTimes.removeFirst();
    }
    ServerTime first = this.serverTimes.getFirst();
    long ms = now - first.ms;
    if (ms >= LEAST_TPS_MS) {
      this.tps = Math.clamp((gameTime - first.gameTime) * MS_PER_SECOND / ms, 1.0, FULL_TPS);
    }
  }

  /** The chunks per tick to ask for, given what Minecraft would ask for. */
  public synchronized float apply(float vanilla) {
    this.lastVanilla = vanilla;
    if (!this.enabled) {
      return vanilla;
    }
    return (float) this.dither(this.cap);
  }

  /**
   * The server sends whole chunks, so a rate in between is made by switching between the two
   * nearest ones it can keep.
   */
  private double dither(double rate) {
    double low;
    double high;
    if (rate >= 1.0) {
      low = Math.floor(rate);
      high = low + 1.0;
    } else {
      double ticks = Math.floor(1.0 / rate);
      high = 1.0 / ticks;
      low = 1.0 / (ticks + 1.0);
    }
    this.ditherError += (rate - low) / (high - low);
    if (this.ditherError < 1.0) {
      return low * ROUND_UP;
    }
    this.ditherError--;
    return high * ROUND_UP;
  }

  /** Starts over, for a new server. */
  synchronized void reset() {
    Arrays.fill(this.recent, Totals.NONE);
    Arrays.fill(this.lineSpeeds, 0.0);
    this.window = 0;
    this.last = Totals.NONE;
    this.bytesPerChunk = Double.NaN;
    this.downloadRate = 0.0;
    this.clearWindows = 0;
    this.tps = FULL_TPS;
    this.serverTimes.clear();
    this.cap = START_CAP;
    this.lastVanilla = Float.NaN;
  }

  synchronized String summary() {
    String speed =
        String.format(
            Locale.ROOT,
            "Download %.0f KB/s (%.1f MB, %d chunks so far).",
            this.downloadRate / 1024.0,
            LinkMeter.BYTES.get() / 1048576.0,
            LinkMeter.CHUNKS.get());
    if (!this.enabled) {
      return speed + " Chunk pacing off.";
    }
    return speed
        + String.format(
            Locale.ROOT,
            " Chunk rate %.2f/tick at %.0f server ticks/s, paced to the connection"
                + " (vanilla would ask %.2f).",
            this.cap,
            this.tps,
            this.lastVanilla);
  }
}
