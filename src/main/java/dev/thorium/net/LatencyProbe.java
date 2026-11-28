package dev.thorium.net;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Locale;

public final class LatencyProbe {
   public static final LatencyProbe INSTANCE = new LatencyProbe(ChunkPacer.INSTANCE);
   public static final long INTERVAL_MS = 250L;
   static final long WINDOW_MS = 120000L;
   private static final double SMOOTHING = 0.2;
   private final ChunkPacer pacer;
   private final ArrayDeque<long[]> samples = new ArrayDeque<>();
   private double smoothed = -1.0;
   private long lastSend;

   LatencyProbe(ChunkPacer pacer) {
      this.pacer = pacer;
   }

   public synchronized boolean shouldSend(long now) {
      if (now - this.lastSend < 250L) {
         return false;
      } else {
         this.lastSend = now;
         return true;
      }
   }

   public synchronized void onSample(long now, long rtt) {
      if (rtt >= 0L && rtt <= 30000L) {
         this.samples.addLast(new long[]{now, rtt});

         while (!this.samples.isEmpty() && now - ((long[])this.samples.peekFirst())[0] > 120000L) {
            this.samples.removeFirst();
         }

         this.smoothed = this.smoothed < 0.0 ? rtt : this.smoothed + (rtt - this.smoothed) * 0.2;
      }
   }

   public synchronized boolean hasData() {
      return !this.samples.isEmpty();
   }

   public synchronized long baseRtt() {
      long min = Long.MAX_VALUE;

      for (long[] s : this.samples) {
         min = Math.min(min, s[1]);
      }

      return this.samples.isEmpty() ? 0L : min;
   }

   public synchronized double currentRtt() {
      return Math.max(this.smoothed, 0.0);
   }

   public synchronized double recentQueueDelay() {
      if (this.samples.isEmpty()) {
         return 0.0;
      } else {
         Iterator<long[]> it = this.samples.descendingIterator();
         long sum = it.next()[1];
         int n = 1;
         if (it.hasNext()) {
            sum += ((long[])it.next())[1];
            n++;
         }

         return Math.max(0.0, (double)sum / n - this.baseRtt());
      }
   }

   public synchronized double queueDelay() {
      return this.samples.isEmpty() ? 0.0 : Math.max(0.0, this.smoothed - this.baseRtt());
   }

   public synchronized void reset() {
      this.samples.clear();
      this.smoothed = -1.0;
      this.pacer.reset();
   }

   public String summary() {
      if (!this.hasData()) {
         return "No ping data yet (multiplayer only).";
      } else {
         long base = this.baseRtt();
         double queue = this.queueDelay();
         String tip = base >= 150L ? " Most of your ping is distance: a closer server or a wired connection is the only real fix." : "";
         return String.format(
            Locale.ROOT,
            "Ping %.0f ms = distance/route %d ms (no mod can change this) + connection clogging %.0f ms (Thorium keeps this low). %s%s",
            this.currentRtt(),
            base,
            queue,
            this.pacer.summary(),
            tip
         );
      }
   }
}
