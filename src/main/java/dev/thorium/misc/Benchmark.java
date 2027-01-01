package dev.thorium.misc;

import dev.thorium.Thorium;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.LongStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

/** "/thorium bench": turns the player round once and reports the frame rate. */
public final class Benchmark {
  private static final int MOST_FPS = 2000;
  private static final double NANOS_PER_SECOND = 1.0E9;
  private static final int SLOWEST_SHARE = 100;
  private static final float FULL_TURN = 360.0F;
  private static @Nullable Benchmark current;
  private static long lastFrame;
  private final Consumer<String> output;
  private final long start = System.nanoTime();
  private final double duration;
  private final float startYaw;
  private final long[] samples;
  private int count;

  private Benchmark(int seconds, float startYaw, Consumer<String> output) {
    this.output = output;
    this.startYaw = startYaw;
    this.duration = seconds * NANOS_PER_SECOND;
    this.samples = new long[seconds * MOST_FPS];
  }

  static void start(int seconds, Consumer<String> output) {
    LocalPlayer player = Minecraft.getInstance().player;
    if (player != null) {
      current = new Benchmark(seconds, player.getYRot(), output);
      output.accept("Thorium benchmark running for " + seconds + " s...");
    }
  }

  public static boolean isRunning() {
    return current != null;
  }

  /** Called after every frame. */
  public static void onFrame() {
    long now = System.nanoTime();
    long interval = now - lastFrame;
    lastFrame = now;
    Benchmark running = current;
    if (running != null && running.frame(now, interval)) {
      current = null;
      running.report();
    }
  }

  /** Returns whether that was the last frame. */
  private boolean frame(long now, long interval) {
    if (this.count < this.samples.length) {
      this.samples[this.count] = interval;
      this.count++;
    }
    double done = (now - this.start) / this.duration;
    LocalPlayer player = Minecraft.getInstance().player;
    if (player != null) {
      float yaw = this.startYaw + FULL_TURN * (float) done;
      player.setYRot(yaw);
      player.yRotO = yaw;
    }
    return done >= 1.0;
  }

  private void report() {
    long[] sorted = Arrays.copyOf(this.samples, this.count);
    Arrays.sort(sorted);
    int slowest = Math.max(1, this.count / SLOWEST_SHARE);
    String result =
        String.format(
            Locale.ROOT,
            "Thorium benchmark: %d frames, average %.1f FPS, 1%% low %.1f FPS",
            this.count,
            fps(sorted),
            fps(Arrays.copyOfRange(sorted, this.count - slowest, this.count)));
    Thorium.LOGGER.info(result);
    this.output.accept(result);
  }

  private static double fps(long[] frames) {
    return frames.length * NANOS_PER_SECOND / LongStream.of(frames).sum();
  }
}
