package dev.thorium.misc;

import dev.thorium.gpu.Gpu;
import dev.thorium.render.TerrainTuner;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.util.profiling.metrics.MetricCategory;
import org.jspecify.annotations.Nullable;

/** Listens to Minecraft's own profiler to know which part of the frame is being drawn. */
public final class GpuProfiler implements ProfilerFiller {
  public static final GpuProfiler SECTIONS = new GpuProfiler();
  private static final int FRAME_END = 7;
  private static final int DEEPEST = 64;
  private static final double NANOS_PER_SECOND = 1.0E9;
  private static final Map<String, FramePart> BY_SECTION =
      Arrays.stream(FramePart.values())
          .filter(part -> !part.section().isEmpty())
          .collect(Collectors.toUnmodifiableMap(FramePart::section, part -> part));
  private final FramePart[] stack = new FramePart[DEEPEST];
  private int depth;
  private @Nullable Gpu gpu;
  private boolean timing;
  private boolean handOver;
  private long timeUntil;

  private GpuProfiler() {}

  private FramePart current() {
    return this.depth == 0 ? FramePart.OTHER : this.stack[Math.min(this.depth, DEEPEST) - 1];
  }

  /** Times frames from now on, for that long. */
  void timeFor(double seconds) {
    this.timeUntil =
        Math.max(this.timeUntil, System.nanoTime() + (long) (seconds * NANOS_PER_SECOND));
  }

  private boolean wanted() {
    boolean watched = System.nanoTime() < this.timeUntil;
    boolean comparing = TerrainTuner.INSTANCE.running() || Benchmark.isRunning();
    // Waiting slows those frames down: only for someone looking at the numbers, never while
    // comparing settings.
    return GpuTimes.byWaiting() ? watched && !comparing : watched || comparing;
  }

  /**
   * Software renderers draw a batch only once it is handed over; handing over each part of the
   * frame keeps them busy.
   */
  public void handOverEachPart(boolean value) {
    this.handOver = value;
  }

  /** Starts timing a frame. */
  public void beginFrame() {
    this.gpu = Gpu.get();
    this.depth = 0;
    if (this.gpu != null) {
      GpuTimes.readCalls(this.gpu);
      this.timing = this.wanted();
      if (this.timing) {
        GpuTimes.beginFrame(this.gpu);
      }
    }
  }

  /** Ends the frame and takes in the times that are ready. */
  public void endFrame() {
    this.mark(FRAME_END);
  }

  private void mark(int label) {
    if (this.timing && this.gpu != null) {
      this.gpu.profilerMark(label);
    }
  }

  /** What is drawn from now on belongs to this part. */
  public void begin(FramePart part) {
    this.mark(part.label());
  }

  /** Ends what {@link #begin} began. */
  public void end() {
    this.mark(this.current().label());
  }

  @Override
  public void startTick() {
    this.depth = 0;
  }

  @Override
  public void endTick() {
    // Only time matters here.
  }

  @Override
  public void push(String name) {
    FramePart parent = this.current();
    FramePart own = BY_SECTION.getOrDefault(name, parent);
    if (this.depth < DEEPEST) {
      this.stack[this.depth] = own;
    }
    this.depth++;
    if (own != parent) {
      this.begin(own);
      if (this.handOver && this.gpu != null) {
        this.gpu.flush();
      }
    }
  }

  @Override
  public void push(Supplier<String> name) {
    this.push(name.get());
  }

  @Override
  public void pop() {
    if (this.depth == 0) {
      return;
    }
    FramePart before = this.current();
    this.depth--;
    if (this.current() != before) {
      this.end();
    }
  }

  @Override
  public void popPush(String name) {
    this.pop();
    this.push(name);
  }

  @Override
  public void popPush(Supplier<String> name) {
    this.popPush(name.get());
  }

  @Override
  public void markForCharting(MetricCategory category) {
    // Only time matters here.
  }

  @Override
  public void incrementCounter(String name, int amount) {
    // Only time matters here.
  }

  @Override
  public void incrementCounter(Supplier<String> name, int amount) {
    // Only time matters here.
  }
}
