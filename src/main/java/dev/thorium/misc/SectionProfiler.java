package dev.thorium.misc;

import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap.Entry;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.util.profiling.metrics.MetricCategory;

/** "/thorium profile": samples for five seconds where Minecraft spends its frame time. */
public final class SectionProfiler implements ProfilerFiller {
  public static final SectionProfiler INSTANCE = new SectionProfiler();
  private static final int DEEPEST = 12;
  private static final int SHOWN = 12;
  private static final int SHOWN_LEVELS = 3;
  private static final double WORTH_SHOWING = 0.05;
  private static final double NANOS_PER_MS = 1.0E6;
  private static final long SAMPLE_NANOS = 5_000_000_000L;
  private static final String SEPARATOR = "/";
  private final String[] names = new String[DEEPEST];
  private final long[] starts = new long[DEEPEST];
  private final long[] childNanos = new long[DEEPEST];
  private final Object2LongMap<String> totals = new Object2LongOpenHashMap<>();
  private int depth;
  private int frames;
  private long sampleStart;
  private boolean sampling;
  private Consumer<List<String>> report = lines -> {};

  private SectionProfiler() {}

  public boolean isSampling() {
    return this.sampling;
  }

  void start(Consumer<List<String>> listener) {
    this.totals.clear();
    this.frames = 0;
    this.depth = 0;
    this.report = listener;
    this.sampleStart = System.nanoTime();
    this.sampling = true;
  }

  @Override
  public void startTick() {
    this.depth = 0;
  }

  @Override
  public void endTick() {
    this.frames++;
    if (this.sampling && System.nanoTime() - this.sampleStart >= SAMPLE_NANOS) {
      this.sampling = false;
      this.report.accept(this.lines());
    }
  }

  private List<String> lines() {
    String title =
        "Biggest costs per frame, own time of each step (" + this.frames + " frames sampled):";
    Stream<String> costs =
        this.totals.object2LongEntrySet().stream()
            .sorted(Comparator.comparingLong(Entry<String>::getLongValue).reversed())
            .limit(SHOWN)
            .filter(entry -> this.ms(entry) >= WORTH_SHOWING)
            .map(entry ->
                String.format(
                    Locale.ROOT, "  %5.2f ms  %s", this.ms(entry), lastLevels(entry.getKey())));
    return Stream.concat(Stream.of(title), costs).toList();
  }

  private double ms(Entry<String> entry) {
    return entry.getLongValue() / NANOS_PER_MS / this.frames;
  }

  private static String lastLevels(String path) {
    String[] levels = path.split(SEPARATOR, -1);
    return Arrays.stream(levels)
        .skip(Math.max(0, levels.length - SHOWN_LEVELS))
        .collect(Collectors.joining(SEPARATOR));
  }

  @Override
  public void push(String name) {
    if (this.depth < DEEPEST) {
      this.names[this.depth] = name;
      this.starts[this.depth] = System.nanoTime();
      this.childNanos[this.depth] = 0L;
    }
    this.depth++;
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
    this.depth--;
    if (this.depth < DEEPEST) {
      long elapsed = System.nanoTime() - this.starts[this.depth];
      if (this.depth > 0) {
        this.childNanos[this.depth - 1] += elapsed;
      }
      String path = String.join(SEPARATOR, Arrays.asList(this.names).subList(0, this.depth + 1));
      this.totals.mergeLong(path, elapsed - this.childNanos[this.depth], Long::sum);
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
