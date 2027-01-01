package dev.thorium.net;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Locale;

/** Measures the ping and tells distance from data waiting in the connection. */
public final class LatencyProbe {
  public static final LatencyProbe INSTANCE = new LatencyProbe(ChunkPacer.INSTANCE);
  private static final long INTERVAL_MS = 250L;
  private static final long WINDOW_MS = 120_000L;
  private static final long MOST_RTT_MS = 30_000L;
  private static final long FAR_MS = 150L;
  private static final double NEW_SHARE = 0.2;
  private final ChunkPacer pacer;
  private final Deque<Sample> samples = new ArrayDeque<>();
  private double smoothed = -1.0;
  private long lastSend;

  private record Sample(long at, long rtt) {}

  LatencyProbe(ChunkPacer pacer) {
    this.pacer = pacer;
  }

  /** Whether it is time to ask the server for an answer again. */
  public synchronized boolean shouldSend(long now) {
    if (now - this.lastSend < INTERVAL_MS) {
      return false;
    }

    this.lastSend = now;
    return true;
  }

  /** Takes one round trip, in milliseconds. */
  public synchronized void onSample(long now, long rtt) {
    if (rtt >= 0L && rtt <= MOST_RTT_MS) {
      this.samples.addLast(new Sample(now, rtt));

      while (!this.samples.isEmpty() && now - this.samples.getFirst().at > WINDOW_MS) {
        this.samples.removeFirst();
      }

      this.smoothed = this.smoothed < 0.0 ? rtt : this.smoothed + (rtt - this.smoothed) * NEW_SHARE;
    }
  }

  /** The quickest answer lately: what is left is distance, which nothing can change. */
  synchronized long baseRtt() {
    return this.samples.stream().mapToLong(Sample::rtt).min().orElse(0L);
  }

  /** How long the last two answers waited behind other data. */
  public synchronized double recentQueueDelay() {
    if (this.samples.isEmpty()) {
      return 0.0;
    }
    Iterator<Sample> newest = this.samples.descendingIterator();
    double rtt = newest.next().rtt;
    if (newest.hasNext()) {
      rtt = (rtt + newest.next().rtt) / 2.0;
    }
    return Math.max(0.0, rtt - this.baseRtt());
  }

  /** Forgets everything, for a new server. */
  public synchronized void reset() {
    this.samples.clear();
    this.smoothed = -1.0;
    this.pacer.reset();
  }

  /** The ping in words, for the F3 screen. */
  public synchronized String summary() {
    if (this.samples.isEmpty()) {
      return "No ping data yet (multiplayer only).";
    }
    long base = this.baseRtt();
    String tip =
        base >= FAR_MS
            ? " Most of your ping is distance: a closer server or a wired connection"
                + " is the only real fix."
            : "";
    return String.format(
        Locale.ROOT,
        "Ping %.0f ms = distance/route %d ms (no mod can change this)"
            + " + connection clogging %.0f ms (Thorium keeps this low). %s%s",
        Math.max(this.smoothed, 0.0),
        base,
        Math.max(0.0, this.smoothed - base),
        this.pacer.summary(),
        tip);
  }
}
