package dev.thorium.misc;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.nativebridge.NativeCore;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

/**
 * Most stutter came from loading threads and Java's compiler all waking at once and pushing the
 * drawing off the processor. In a world, those now wait their turn.
 */
public final class SmoothFrames {
  /** New threads come along all the time. */
  private static final long SECONDS_BETWEEN = 1L;

  private static boolean started;

  private SmoothFrames() {}

  /** Starts with the first world, so that the game itself starts as fast as ever. */
  public static void init() {
    ClientPlayConnectionEvents.JOIN.register((listener, sender, minecraft) -> start());
  }

  private static void start() {
    NativeCore core = NativeCore.get();
    if (started || core == null || !ThoriumConfig.get().smoothFrames) {
      return;
    }
    started = true;
    int threads = core.calmThreads();
    Thorium.LOGGER.info("{} background threads now let the drawing go first", threads);
    Thread.ofPlatform().name("Thorium Smooth Frames").daemon().start(() -> keepCalm(core));
  }

  private static void keepCalm(NativeCore core) {
    try {
      while (true) {
        TimeUnit.SECONDS.sleep(SECONDS_BETWEEN);
        core.calmThreads();
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
