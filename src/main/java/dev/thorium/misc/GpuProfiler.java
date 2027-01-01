package dev.thorium.misc;

import dev.thorium.gpu.Gpu;
import dev.thorium.render.TerrainTuner;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.util.profiling.metrics.MetricCategory;

public final class GpuProfiler implements ProfilerFiller {
   public static final GpuProfiler SECTIONS = new GpuProfiler();
   public static final int FRAME_START = 0;
   public static final int OPAQUE_START = 1;
   public static final int OPAQUE_END = 2;
   public static final int TRANSLUCENT_START = 3;
   public static final int TRANSLUCENT_END = 4;
   public static final int FRAME_END = 7;
   public static final int SKY = 8;
   public static final int CLOUDS = 9;
   public static final int WEATHER = 10;
   public static final int ENTITIES = 11;
   public static final int SEE_THROUGH_ENTITIES = 12;
   public static final int HAND = 13;
   public static final int HUD = 14;
   public static final int DEPTH_COPY = 15;
   public static final int ON_TOP = 16;
   public static final int CLEAR = 17;
   public static final int SCREEN_EFFECTS = 18;
   private static final int LABELS = 20;
   private static final String[] LABEL_NAMES = new String[20];
   private static final Object2IntOpenHashMap<String> SECTION_LABELS = new Object2IntOpenHashMap<>();
   private static final double SMOOTHING = 0.05;
   private static boolean anyNonZero;
   private static boolean ready;
   private static boolean timing;
   /** The driver's timers stay empty, so some frames are timed by waiting for the card at each part. */
   private static boolean byWaiting;
   /** Timed by waiting: how long the processor had nothing to do but wait for the card. */
   public static double waitedMs;
   private static long timeUntil;
   private static final double[] results = new double[160];
   public static double gpuFrameMs;
   public static double opaqueMs;
   public static double translucentMs;
   public static final double[] labelMs = new double[20];
   public static final double[] callMs = new double[5];
   private static final double[] callSample = new double[5];
   public static double cpuFrameMs;
   private static long lastFrameNanos;
   private final int[] stack = new int[64];
   private int depth;

   private GpuProfiler() {
   }

   private static int current() {
      GpuProfiler p = SECTIONS;
      return p.depth == 0 ? 0 : p.stack[Math.min(p.depth, p.stack.length) - 1];
   }

   public static void timeFor(double seconds) {
      timeUntil = Math.max(timeUntil, System.nanoTime() + (long)(seconds * 1.0E9));
   }

   private static boolean wanted() {
      if (byWaiting) {
         // Waiting slows those frames down: only for someone looking at the numbers, never while comparing settings.
         return System.nanoTime() < timeUntil && !TerrainTuner.INSTANCE.running() && !Benchmark.isRunning();
      }

      return System.nanoTime() < timeUntil || TerrainTuner.INSTANCE.running() || Benchmark.isRunning() || Boolean.getBoolean("thorium.logStats");
   }

   public static void mark(int point) {
      Gpu gpu = ready && timing ? Gpu.get() : null;
      if (gpu != null) {
         gpu.profilerMark(point != 2 && point != 4 ? point : current());
      }
   }

   public static void begin(int label) {
      mark(label);
   }

   public static void end() {
      mark(current());
   }

   /** Set by the terrain pipeline when it draws in pieces: then each part of the frame is handed over too. */
   public static volatile boolean flushBetweenParts;

   /** Software renderers draw a batch only once it is handed over; handing it over per part of the frame keeps them busy. */
   private static void flushQueued() {
      if (flushBetweenParts && ready) {
         Gpu gpu = Gpu.get();
         if (gpu != null) {
            gpu.flush();
         }
      }
   }

   public static void beginFrame() {
      Gpu gpu = Gpu.get();
      if (gpu != null) {
         ready = true;
         SECTIONS.depth = 0;
         long now = System.nanoTime();
         if (lastFrameNanos != 0L) {
            cpuFrameMs = smooth(cpuFrameMs, (now - lastFrameNanos) / 1000000.0);
         }

         lastFrameNanos = now;
         gpu.cpuTimings(callSample);

         for (int i = 0; i < callMs.length; i++) {
            callMs[i] = smooth(callMs[i], callSample[i]);
         }

         timing = wanted();
         if (timing) {
            int finished = gpu.profilerBeginFrame(results);
            if (finished < 0) {
               byWaiting = true;
               finished = -finished;
               waitedMs = waitedMs == 0.0 ? results[19] : waitedMs + (results[19] - waitedMs) * 0.3;
               results[19] = 0.0;
            }

            for (int i = 0; i < finished; i++) {
               int o = i * 20;
               double total = results[o];
               if (total > 0.0) {
                  anyNonZero = true;
               }

               gpuFrameMs = timed(gpuFrameMs, total);
               opaqueMs = timed(opaqueMs, results[o + 1]);
               translucentMs = timed(translucentMs, results[o + 3]);
               double named = 0.0;

               for (int l = 1; l < 20; l++) {
                  labelMs[l] = timed(labelMs[l], results[o + l]);
                  named += results[o + l];
               }

               labelMs[0] = timed(labelMs[0], Math.max(0.0, total - named));
            }
         }
      }
   }

   public static void endFrame() {
      mark(7);
   }

   public static boolean byWaiting() {
      return byWaiting;
   }

   public static boolean available() {
      return ready && anyNonZero;
   }

   /** Frames timed by waiting are rare, so each counts for more. */
   private static double timed(double current, double sample) {
      return byWaiting && current != 0.0 ? current + (sample - current) * 0.3 : smooth(current, sample);
   }

   private static double smooth(double current, double sample) {
      return current == 0.0 ? sample : current + (sample - current) * 0.05;
   }

   public static String callSummary() {
      return String.format(
         Locale.ROOT,
         "Inside Thorium's GL calls (CPU ms): draws %.2f, state %.2f, chunk list %.2f, uploads %.2f, depth copy %.2f",
         callMs[2],
         callMs[0],
         callMs[1],
         callMs[3],
         callMs[4]
      );
   }

   /** The costliest parts of the frame on the graphics card, for F3. Empty when the driver gives no times. */
   public static String topParts(int count) {
      if (!available()) {
         return "";
      }

      Integer[] order = new Integer[LABELS];
      for (int i = 0; i < LABELS; i++) {
         order[i] = i;
      }

      Arrays.sort(order, (a, b) -> Double.compare(labelMs[b], labelMs[a]));
      StringBuilder out = new StringBuilder(byWaiting ? "GPU ms (approx):" : "GPU ms:");
      for (int n = 0; n < count && labelMs[order[n]] >= 0.05; n++) {
         int l = order[n];
         String name = switch (l) {
            case FRAME_START -> "other";
            case OPAQUE_START -> "terrain";
            case TRANSLUCENT_START -> "water/glass";
            default -> LABEL_NAMES[l] == null ? "#" + l : LABEL_NAMES[l];
         };
         out.append(String.format(Locale.ROOT, "%s %s %.1f", n == 0 ? "" : ",", name, labelMs[l]));
      }

      return out.toString();
   }

   public static String restSummary() {
      if (!available()) {
         return "";
      } else {
         Integer[] order = new Integer[20];

         for (int i = 0; i < 20; i++) {
            order[i] = i;
         }

         Arrays.sort(order, (a, b) -> Double.compare(labelMs[b], labelMs[a]));
         StringBuilder out = new StringBuilder("GPU besides terrain (ms):");
         Integer[] var2 = order;
         int var3 = order.length;

         for (int var4 = 0; var4 < var3; var4++) {
            int l = var2[var4];
            if (l != 1 && l != 3 && !(labelMs[l] < 0.05)) {
               out.append(String.format(Locale.ROOT, " %s %.2f,", l == 0 ? "other" : (LABEL_NAMES[l] == null ? "#" + l : LABEL_NAMES[l]), labelMs[l]));
            }
         }

         out.setLength(out.length() - 1);
         return out.toString();
      }
   }

   public static String summary() {
      if (!available()) {
         return "GPU timing unavailable on this driver (see the CPU breakdown below)";
      } else {
         boolean gpuBound = gpuFrameMs >= cpuFrameMs * 0.85;
         return String.format(
            Locale.ROOT,
            "frame %.2f ms (%.0f fps) | GPU %.2f ms: terrain %.2f, water/glass %.2f, rest %.2f | %s",
            cpuFrameMs,
            cpuFrameMs > 0.0 ? 1000.0 / cpuFrameMs : 0.0,
            gpuFrameMs,
            opaqueMs,
            translucentMs,
            Math.max(0.0, gpuFrameMs - opaqueMs - translucentMs),
            gpuBound ? "GPU-bound: lower render distance helps" : "CPU-bound: fewer entities/chunks or a lower render distance helps"
         );
      }
   }

   public void startTick() {
      this.depth = 0;
   }

   public void endTick() {
   }

   public void push(String name) {
      int parent = current();
      int label = SECTION_LABELS.getInt(name);
      int own = label < 0 ? parent : label;
      if (this.depth < this.stack.length) {
         this.stack[this.depth] = own;
      }

      this.depth++;
      if (own != parent) {
         mark(own);
         flushQueued();
      }
   }

   public void push(Supplier<String> name) {
      this.push(name.get());
   }

   public void pop() {
      if (this.depth != 0) {
         int was = current();
         this.depth--;
         int now = current();
         if (now != was) {
            mark(now);
         }
      }
   }

   public void popPush(String name) {
      this.pop();
      this.push(name);
   }

   public void popPush(Supplier<String> name) {
      this.pop();
      this.push(name.get());
   }

   public void markForCharting(MetricCategory category) {
   }

   public void incrementCounter(String name, int amount) {
   }

   public void incrementCounter(Supplier<String> name, int amount) {
   }

   static {
      SECTION_LABELS.defaultReturnValue(-1);
      SECTION_LABELS.put("clear", 17);
      SECTION_LABELS.put("sky", 8);
      SECTION_LABELS.put("clouds", 9);
      SECTION_LABELS.put("weather", 10);
      SECTION_LABELS.put("renderSolidFeatures", 11);
      SECTION_LABELS.put("renderTranslucentFeatures", 12);
      SECTION_LABELS.put("always_on_top", 16);
      SECTION_LABELS.put("hand", 13);
      SECTION_LABELS.put("screenEffects", 18);
      SECTION_LABELS.put("gui", 14);
      LABEL_NAMES[8] = "sky";
      LABEL_NAMES[9] = "clouds";
      LABEL_NAMES[10] = "rain/border";
      LABEL_NAMES[11] = "mobs/block entities";
      LABEL_NAMES[12] = "see-through entities";
      LABEL_NAMES[13] = "hand";
      LABEL_NAMES[14] = "HUD";
      LABEL_NAMES[15] = "depth copy";
      LABEL_NAMES[16] = "outlines/on top";
      LABEL_NAMES[17] = "clear";
      LABEL_NAMES[18] = "screen effects";
   }
}
