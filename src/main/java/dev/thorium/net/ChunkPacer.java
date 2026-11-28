package dev.thorium.net;

import dev.thorium.Thorium;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;

public final class ChunkPacer {
   public static final ChunkPacer INSTANCE = new ChunkPacer();
   public static final long WINDOW_MS = 500L;
   private static final boolean TRACE = Boolean.getBoolean("thorium.paceTrace");
   static final int HISTORY = 4;
   static final int LINE_HISTORY = 60;
   static final double DEFAULT_TARGET_MS = 40.0;
   double targetMs = 40.0;
   static final double GAIN = 0.2;
   static final double START_CAP = 2.0;
   static final double MIN_CAP = 0.05;
   static final double MAX_CAP = 64.0;
   private final long[] windowBytes = new long[4];
   private final long[] windowChunks = new long[4];
   private final long[] windowMs = new long[4];
   private final double[] lineSamples = new double[60];
   private int window;
   private long lastTime = -1L;
   private long lastBytes;
   private long lastChunks;
   private double bytesPerChunk = Double.NaN;
   private double arrivalRate;
   private double downloadRate;
   private volatile double cap = 2.0;
   private volatile boolean enabled;
   private volatile float lastVanilla = Float.NaN;
   private double ditherError;
   private int clearWindows;
   private double tps = 20.0;
   private final ArrayDeque<long[]> serverTimes = new ArrayDeque<>();

   public void setEnabled(boolean enabled) {
      this.enabled = enabled;
   }

   public synchronized void setTargetMs(double targetMs) {
      this.targetMs = Math.clamp(targetMs, 10.0, 500.0);
   }

   public synchronized void onWindow(long now, long bytes, long chunks, double queueDelayMs) {
      if (this.lastTime < 0L) {
         this.lastTime = now;
         this.lastBytes = bytes;
         this.lastChunks = chunks;
      } else {
         long dt = now - this.lastTime;
         if (dt > 0L) {
            long dBytes = bytes - this.lastBytes;
            long dChunks = chunks - this.lastChunks;
            this.lastTime = now;
            this.lastBytes = bytes;
            this.lastChunks = chunks;
            this.downloadRate = dBytes * 1000.0 / dt;
            if (dChunks >= 2L) {
               double sample = (double)dBytes / dChunks;
               this.bytesPerChunk = Double.isNaN(this.bytesPerChunk) ? sample : this.bytesPerChunk + (sample - this.bytesPerChunk) * 0.2;
            }

            int slot = this.window++;
            int recent = slot % 4;
            this.windowBytes[recent] = dBytes;
            this.windowChunks[recent] = dChunks;
            this.windowMs[recent] = dt;
            long sumBytes = 0L;
            long sumChunks = 0L;
            long sumMs = 0L;

            for (int i = 0; i < 4; i++) {
               sumBytes += this.windowBytes[i];
               sumChunks += this.windowChunks[i];
               sumMs += this.windowMs[i];
            }

            if (sumChunks != 0L && !Double.isNaN(this.bytesPerChunk)) {
               this.arrivalRate = sumBytes * 1000.0 / sumMs;
               this.lineSamples[slot % 60] = queueDelayMs >= this.targetMs / 2.0 ? this.downloadRate : 0.0;
               double line = 0.0;

               for (double v : this.lineSamples) {
                  line = Math.max(line, v);
               }

               this.clearWindows = queueDelayMs < this.targetMs / 4.0 ? this.clearWindows + 1 : 0;
               double next;
               if (this.clearWindows >= 3) {
                  next = this.cap * 1.4;
                  if (line > 0.0) {
                     next = Math.min(next, Math.max(this.cap, 1.25 * line / this.bytesPerChunk / this.tps));
                  }
               } else {
                  double factor = Math.clamp(1.0 + 0.2 * (this.targetMs - queueDelayMs) / this.targetMs, 0.5, 1.5);
                  next = factor * this.arrivalRate / this.bytesPerChunk / this.tps;
               }

               this.cap = Math.clamp(next, 0.05, 64.0);
               if (TRACE) {
                  Thorium.LOGGER
                     .info(
                        "[pace] q={} arrival={} dl={} line={} bpc={} clear={} cap={}",
                        new Object[]{
                           Math.round(queueDelayMs),
                           Math.round(this.arrivalRate),
                           Math.round(this.downloadRate),
                           Math.round(line),
                           Math.round(this.bytesPerChunk),
                           this.clearWindows,
                           String.format(Locale.ROOT, "%.2f", this.cap)
                        }
                     );
               }
            }
         }
      }
   }

   public synchronized void onServerTime(long gameTime, long now) {
      if (this.serverTimes.isEmpty() || this.serverTimes.peekLast()[0] != gameTime) {
         this.serverTimes.addLast(new long[]{gameTime, now});

         while (this.serverTimes.size() > 2 && now - ((long[])this.serverTimes.peekFirst())[1] > 5000L) {
            this.serverTimes.removeFirst();
         }

         long[] first = this.serverTimes.peekFirst();
         long ms = now - first[1];
         if (ms >= 2000L) {
            this.tps = Math.clamp((gameTime - first[0]) * 1000.0 / ms, 1.0, 20.0);
         }
      }
   }

   public synchronized double tps() {
      return this.tps;
   }

   public double cap() {
      return this.cap;
   }

   public synchronized double arrivalRate() {
      return this.arrivalRate;
   }

   public float apply(float vanilla) {
      this.lastVanilla = vanilla;
      if (!this.enabled) {
         return vanilla;
      } else {
         synchronized (this) {
            return (float)this.dither(this.cap);
         }
      }
   }

   private double dither(double rate) {
      double lo;
      double hi;
      if (rate >= 1.0) {
         lo = Math.floor(rate);
         hi = lo + 1.0;
      } else {
         int k = (int)Math.floor(1.0 / rate);
         hi = 1.0 / k;
         lo = 1.0 / (k + 1);
      }

      this.ditherError += (rate - lo) / (hi - lo);
      double level = lo;
      if (this.ditherError >= 1.0) {
         this.ditherError--;
         level = hi;
      }

      return level * 1.0001;
   }

   public synchronized void reset() {
      Arrays.fill(this.windowBytes, 0L);
      Arrays.fill(this.windowChunks, 0L);
      Arrays.fill(this.windowMs, 0L);
      Arrays.fill(this.lineSamples, 0.0);
      this.window = 0;
      this.lastTime = -1L;
      this.bytesPerChunk = Double.NaN;
      this.arrivalRate = 0.0;
      this.downloadRate = 0.0;
      this.clearWindows = 0;
      this.tps = 20.0;
      this.serverTimes.clear();
      this.cap = 2.0;
      this.lastVanilla = Float.NaN;
   }

   synchronized String summary() {
      String speed = String.format(
         Locale.ROOT, "Download %.0f KB/s (%.1f MB, %d chunks so far).", this.downloadRate / 1024.0, LinkMeter.BYTES.get() / 1048576.0, LinkMeter.CHUNKS.get()
      );
      return !this.enabled
         ? speed + " Chunk pacing off."
         : speed
            + String.format(
               Locale.ROOT,
               " Chunk rate %.2f/tick at %.0f server ticks/s, paced to the connection (vanilla would ask %.2f).",
               this.cap,
               this.tps,
               this.lastVanilla
            );
   }
}
