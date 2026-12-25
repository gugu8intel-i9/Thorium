package dev.thorium.render;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.cull.HiZ;
import dev.thorium.gpu.Gpu;
import dev.thorium.misc.GpuProfiler;
import dev.thorium.world.SectionManager;
import dev.thorium.world.ThoriumWorld;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

public final class TerrainTuner {
   public static final TerrainTuner INSTANCE = new TerrainTuner();
   private static final long AUTO_DELAY_NANOS = Long.getLong("thorium.tuneDelaySeconds", 20L) * 1000000000L;
   private static final long AUTO_DEADLINE_NANOS = AUTO_DELAY_NANOS + 70000000000L;
   private static final long SETTLE_NANOS = 1500000000L;
   private static final long REBUILD_NANOS = 40000000000L;
   private static final long MEASURE_NANOS = 2000000000L;
   private static final int MAX_PENDING_BUILDS = 300;
   private TerrainTuner.@Nullable Search search;
   @Nullable
   private Consumer<String> output;
   private long worldSince;
   private long phaseStart;
   private long lastFrame;
   private boolean measuring;
   private boolean rebuilding;
   private static final int CHECKS = 1;
   /** 0, or the occlusion check after the search: 1 measures hiding with the card's depth, 2 with depth drawn on the processor, 3 none. */
   private int occlusionPhase;
   private double occlusionOnMs;
   private double occlusionRasterMs;
   private boolean gpuTimed;
   private boolean autoChecked;
   private double[] samples = new double[4096];
   private int sampleCount;
   private String lastTable = "";

   TerrainTuner() {
   }

   public boolean running() {
      return this.search != null;
   }

   public String lastTable() {
      return this.lastTable;
   }

   public void applySaved(TerrainPipeline pipeline) {
      String forced = System.getProperty("thorium.terrainVariant");
      if (forced != null) {
         pipeline.setVariant(TerrainVariant.decode(forced));
         this.autoChecked = true;
      } else {
         ThoriumConfig config = ThoriumConfig.get();
         if (!config.terrainVariant.isBlank() && renderer().equals(config.tunedRenderer)) {
            pipeline.setVariant(TerrainVariant.decode(config.terrainVariant));
         }
      }
   }

   public boolean start(@Nullable Consumer<String> output) {
      TerrainPipeline pipeline = ThoriumWorld.INSTANCE.pipeline();
      if (pipeline == null || this.search != null) {
         return false;
      } else if (pipeline.gpuCullingActive()) {
         this.say(output, "Thorium: this GPU draws terrain itself (tier A); nothing to tune.");
         return false;
      } else {
         this.output = output;
         TerrainVariant start = pipeline.variant();
         if (start.flat() < 0) {
            start = start.withFlat(start.flatFor(pipeline.tier()));
         }

         if (start.merge() < 0) {
            start = start.withMerge(start.mergeFor(pipeline.tier()));
         }

         this.search = new TerrainTuner.Search(start, pipeline.tier() == TerrainPipeline.Tier.C);
         this.apply(pipeline, this.search.current());
         this.phaseStart = System.nanoTime();
         this.measuring = false;
         this.sampleCount = 0;
         this.say(output, "Thorium: tuning terrain drawing (about a minute). Stand still for best results.");
         return true;
      }
   }

   public void onFrame(long now) {
      long interval = this.lastFrame == 0L ? 0L : now - this.lastFrame;
      this.lastFrame = now;
      Minecraft minecraft = Minecraft.getInstance();
      TerrainPipeline pipeline = ThoriumWorld.INSTANCE.pipeline();
      if (minecraft.level != null && pipeline != null) {
         if (this.worldSince == 0L) {
            this.worldSince = now;
         }

         TerrainTuner.Search search = this.search;
         if (search == null) {
            this.maybeAutoStart(now, pipeline);
         } else if (minecraft.isPaused() || !minecraft.isWindowActive()) {
            this.phaseStart = now;
            this.measuring = false;
         } else if (this.rebuilding) {
            SectionManager manager = ThoriumWorld.INSTANCE.manager();
            boolean done = manager != null && manager.pendingBuilds() == 0 && ThoriumWorld.INSTANCE.visibleSections().stream().allMatch(s -> s.built);
            if (done || now - this.phaseStart > 40000000000L) {
               this.rebuilding = false;
               this.phaseStart = now;
            }
         } else if (!this.measuring) {
            if (now - this.phaseStart >= 1500000000L) {
               this.measuring = true;
               this.gpuTimed = GpuProfiler.available() && !GpuProfiler.byWaiting();
               this.phaseStart = now;
               this.sampleCount = 0;
               pipeline.drawNanos = 0L;
            }
         } else {
            double cpuDraw = pipeline.drawNanos / 1000000.0;
            pipeline.drawNanos = 0L;
            // The occlusion check compares whole frames: hiding costs processor time and a depth copy, and saves drawing.
            boolean frames = this.occlusionPhase > 0 || !this.gpuTimed;
            double sample = frames ? interval / 1000000.0 : Math.max(GpuProfiler.opaqueMs + GpuProfiler.translucentMs, cpuDraw);
            if ((!frames || interval > 0L) && this.sampleCount < this.samples.length) {
               this.samples[this.sampleCount++] = sample;
            }

            if (now - this.phaseStart >= (this.occlusionPhase > 0 ? 3000000000L : 2000000000L)) {
               double ms = median(this.samples, this.sampleCount);
               ThoriumConfig config = ThoriumConfig.get();
               if (this.occlusionPhase == 1) {
                  this.occlusionOnMs = ms;
                  config.rasterOcclusion = true;
                  HiZ.INSTANCE.reset();
                  this.occlusionPhase = 2;
                  this.phaseStart = now;
                  this.measuring = false;
                  return;
               }

               if (this.occlusionPhase == 2) {
                  this.occlusionRasterMs = ms;
                  config.occlusionPays = false;
                  this.occlusionPhase = 3;
                  this.phaseStart = now;
                  this.measuring = false;
                  return;
               }

               if (this.occlusionPhase == 3) {
                  config.rasterOcclusion = this.occlusionRasterMs < this.occlusionOnMs * 0.97;
                  HiZ.INSTANCE.reset();
                  double on = config.rasterOcclusion ? this.occlusionRasterMs : this.occlusionOnMs;
                  // Off only when clearly faster: hiding also spares mobs and block entities behind hills.
                  config.occlusionPays = !(ms < on * 0.97);
                  this.occlusionPhase = 0;
                  this.say(this.output, String.format(java.util.Locale.ROOT, "  %6.2f ms  hiding things behind terrain: depth from the graphics card (frame time)", this.occlusionOnMs));
                  this.say(this.output, String.format(java.util.Locale.ROOT, "  %6.2f ms  hiding things behind terrain: depth drawn on the processor (frame time)", this.occlusionRasterMs));
                  this.say(this.output, String.format(java.util.Locale.ROOT, "  %6.2f ms  hiding things behind terrain: off (frame time)", ms));
                  this.finish(pipeline, search);
                  return;
               }

               search.report(ms);
               if (search.done()) {
                  if (config.sectionOcclusion || config.entityOcclusion) {
                     config.occlusionPays = true;
                     config.rasterOcclusion = false;
                     HiZ.INSTANCE.reset();
                     this.occlusionPhase = 1;
                     this.apply(pipeline, search.best());
                     this.phaseStart = now;
                     this.measuring = false;
                  } else {
                     this.finish(pipeline, search);
                  }
               } else {
                  this.apply(pipeline, search.current());
                  this.phaseStart = now;
                  this.measuring = false;
               }
            }
         }
      } else {
         this.worldSince = 0L;
         this.autoChecked = false;
         if (this.search != null) {
            this.search = null;
            if (this.occlusionPhase > 0) {
               // Left mid-check: back to the safe default.
               ThoriumConfig.get().occlusionPays = true;
               ThoriumConfig.get().rasterOcclusion = false;
               this.occlusionPhase = 0;
            }
         }
      }
   }

   private void maybeAutoStart(long now, TerrainPipeline pipeline) {
      ThoriumConfig config = ThoriumConfig.get();
      if (!this.autoChecked && config.autoTune && now - this.worldSince >= AUTO_DELAY_NANOS) {
         SectionManager manager = ThoriumWorld.INSTANCE.manager();
         if (manager != null && (manager.pendingBuilds() <= 300 || now - this.worldSince >= AUTO_DEADLINE_NANOS)) {
            this.autoChecked = true;
            if (!pipeline.gpuCullingActive() && (!renderer().equals(config.tunedRenderer) || config.tunedChecks < CHECKS)) {
               this.start(null);
            }
         }
      }
   }

   private void apply(TerrainPipeline pipeline, TerrainVariant variant) {
      if (pipeline.setVariant(variant)) {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft.level != null) {
            ThoriumWorld.INSTANCE.reset(minecraft.level, minecraft.options);
         }

         this.rebuilding = true;
      }
   }

   private void finish(TerrainPipeline pipeline, TerrainTuner.Search search) {
      TerrainVariant best = search.best();
      this.apply(pipeline, best);
      ThoriumConfig config = ThoriumConfig.get();
      config.terrainVariant = best.encode();
      config.tunedRenderer = renderer();
      config.tunedChecks = CHECKS;
      ThoriumConfig.save();
      this.lastTable = search.table();
      Consumer<String> output = this.output;
      this.search = null;
      this.output = null;

      for (String line : this.lastTable.split("\n")) {
         this.say(output, line);
      }

      this.say(output, "Thorium: using " + best.describe() + (!config.occlusionPays ? ", no hiding behind terrain" : config.rasterOcclusion ? ", hiding by depth drawn on the processor" : "") + ".");
   }

   private void say(@Nullable Consumer<String> output, String line) {
      Thorium.LOGGER.info("[tune] {}", line);
      if (output != null) {
         output.accept(line);
      }
   }

   static String renderer() {
      Gpu gpu = Gpu.get();
      return gpu == null ? "" : gpu.renderer();
   }

   static double median(double[] values, int count) {
      if (count == 0) {
         return Double.MAX_VALUE;
      } else {
         double[] copy = Arrays.copyOf(values, count);
         Arrays.sort(copy);
         return count % 2 == 1 ? copy[count / 2] : (copy[count / 2 - 1] + copy[count / 2]) * 0.5;
      }
   }

   static final class Search {
      private static final double MIN_GAIN = 0.97;
      private final List<TerrainVariant> queue = new ArrayList<>();
      private final List<String> rows = new ArrayList<>();
      private TerrainVariant best;
      private double bestMs = Double.MAX_VALUE;
      private int dimension = -1;
      private TerrainVariant current;
      private final boolean plainVertices;

      Search(TerrainVariant start) {
         this(start, false);
      }

      Search(TerrainVariant start, boolean plainVertices) {
         this.plainVertices = plainVertices;
         this.best = start;
         this.current = start;
      }

      TerrainVariant current() {
         return this.current;
      }

      TerrainVariant best() {
         return this.best;
      }

      boolean done() {
         return this.current == null;
      }

      void report(double ms) {
         this.rows.add(String.format("  %6.2f ms  %s", ms, this.current.describe()));
         if (this.dimension < 0) {
            this.bestMs = ms;
         } else if (ms < this.bestMs * 0.97) {
            this.best = this.current;
            this.bestMs = ms;
         }

         this.advance();
      }

      private void advance() {
         while (this.queue.isEmpty()) {
            this.dimension++;
            if (this.dimension >= 6) {
               this.current = null;
               return;
            }

            for (TerrainVariant v : this.options(this.dimension)) {
               if (!v.equals(this.best)) {
                  this.queue.add(v);
               }
            }
         }

         this.current = this.queue.removeFirst();
      }

      private List<TerrainVariant> options(int dimension) {
         TerrainVariant b = this.best;
         if (!this.plainVertices || dimension != 0) {
            return switch (dimension) {
               case 0 -> List.of(b.withFlat(true), b.withFlat(false));
               case 1 -> b.flat() == 1 || this.plainVertices ? List.of() : List.of(b.withMergeGap(256), b.withMergeGap(4096), b.withMergeGap(0), b.withMergeGap(-1));
               case 2 -> List.of(b.withRegions(false), b.withRegions(true));
               case 3 -> List.of(b.withSampling(0), b.withSampling(1), b.withSampling(2), b.withSampling(3));
               case 4 -> this.plainVertices ? List.of(b.withPieces(false), b.withPieces(true)) : List.of(b.withDummyAttribute(false), b.withDummyAttribute(true));
               default -> List.of(b.withMerge(b.merge() != 1));
            };
         } else {
            return List.of();
         }
      }

      String table() {
         StringBuilder out = new StringBuilder("Thorium tune (median terrain time per setting):");

         for (String row : this.rows) {
            out.append('\n').append(row);
         }

         return out.toString();
      }
   }
}
