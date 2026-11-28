package dev.thorium.misc;

import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap.Entry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.util.profiling.metrics.MetricCategory;
import org.jspecify.annotations.Nullable;

public final class SectionProfiler implements ProfilerFiller {
   public static final SectionProfiler INSTANCE = new SectionProfiler();
   private static final int MAX_DEPTH = 12;
   private static final long SAMPLE_NANOS = 5000000000L;
   private final String[] names = new String[64];
   private final long[] starts = new long[64];
   private final long[] childNanos = new long[64];
   private int depth;
   private final Object2LongOpenHashMap<String> totals = new Object2LongOpenHashMap();
   private int frames;
   private long sampleStart;
   private volatile boolean sampling;
   @Nullable
   private Consumer<List<String>> report;

   private SectionProfiler() {
   }

   public boolean isSampling() {
      return this.sampling;
   }

   public void start(Consumer<List<String>> report) {
      this.totals.clear();
      this.frames = 0;
      this.depth = 0;
      this.report = report;
      this.sampleStart = 0L;
      this.sampling = true;
   }

   public void startTick() {
      this.depth = 0;
      if (this.sampleStart == 0L) {
         this.sampleStart = System.nanoTime();
      }
   }

   public void endTick() {
      this.frames++;
      if (System.nanoTime() - this.sampleStart >= 5000000000L) {
         this.sampling = false;
         Consumer<List<String>> out = this.report;
         this.report = null;
         if (out != null) {
            out.accept(this.lines());
         }
      }
   }

   List<String> lines() {
      List<String> lines = new ArrayList<>();
      if (this.frames == 0) {
         return lines;
      } else {
         List<Entry<String>> entries = new ArrayList<>(this.totals.object2LongEntrySet());
         entries.sort((a, b) -> Long.compare(b.getLongValue(), a.getLongValue()));
         lines.add(String.format(Locale.ROOT, "Biggest costs per frame, own time of each step (%d frames sampled):", this.frames));
         int shown = 0;

         for (Entry<String> e : entries) {
            String path = (String)e.getKey();
            double ms = e.getLongValue() / 1000000.0 / this.frames;
            if (ms < 0.05) {
               break;
            }

            String[] parts = path.split("/");
            String shortPath = String.join("/", Arrays.copyOfRange(parts, Math.max(0, parts.length - 3), parts.length));
            lines.add(String.format(Locale.ROOT, "  %5.2f ms  %s", ms, shortPath));
            if (++shown == 12) {
               break;
            }
         }

         return lines;
      }
   }

   public void push(String name) {
      if (this.depth < this.names.length) {
         this.names[this.depth] = name;
         this.starts[this.depth] = System.nanoTime();
         this.childNanos[this.depth] = 0L;
      }

      this.depth++;
   }

   public void push(Supplier<String> name) {
      this.push(name.get());
   }

   public void pop() {
      if (this.depth != 0) {
         this.depth--;
         if (this.depth < this.names.length) {
            long elapsed = System.nanoTime() - this.starts[this.depth];
            if (this.depth > 0) {
               this.childNanos[this.depth - 1] = this.childNanos[this.depth - 1] + elapsed;
            }

            if (this.depth >= 12) {
               return;
            }

            StringBuilder path = new StringBuilder();

            for (int i = 0; i <= this.depth; i++) {
               if (i > 0) {
                  path.append('/');
               }

               path.append(this.names[i]);
            }

            this.totals.addTo(path.toString(), elapsed - this.childNanos[this.depth]);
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
}
