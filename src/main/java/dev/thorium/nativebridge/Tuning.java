package dev.thorium.nativebridge;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;

/** The core's search for the fastest way of drawing the land. */
public final class Tuning {
  private static final int TEXT_BYTES = 8192;
  private static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT;
  private static final ValueLayout.OfLong LONG = ValueLayout.JAVA_LONG;
  private static final ValueLayout ADDR = ValueLayout.ADDRESS;
  private static final MethodHandle RESTORE =
      NativeLibrary.linkHeap("thorium_tuner_restore", FunctionDescriptor.ofVoid(ADDR, INT));
  private static final MethodHandle START =
      NativeLibrary.link("thorium_tuner_start", FunctionDescriptor.ofVoid(LONG));
  private static final MethodHandle STOP =
      NativeLibrary.link("thorium_tuner_stop", FunctionDescriptor.ofVoid());
  private static final MethodHandle FRAME =
      NativeLibrary.link(
          "thorium_tuner_frame",
          FunctionDescriptor.of(INT, LONG, INT, INT, ValueLayout.JAVA_DOUBLE));
  private static final MethodHandle READ =
      NativeLibrary.link("thorium_tuner_text", FunctionDescriptor.of(INT, INT, ADDR, INT));
  private static final MemorySegment TEXT = Land.memory(ValueLayout.JAVA_BYTE, TEXT_BYTES);

  private Tuning() {}

  /** What can be read. */
  public enum Text {
    /** What to tell the player now; given only once. */
    NEWS(0),
    /** The way the land is drawn, for the config file. */
    SAVED(1),
    /** The same in words. */
    WORDS(2),
    /** What the last tuning measured. */
    TABLE(3);

    private final int code;

    Text(int code) {
      this.code = code;
    }
  }

  /** A way of finding what is hidden behind the land. */
  public enum Hiding {
    CARD,
    PROCESSOR,
    OFF
  }

  /**
   * What to do after a frame: build the world again, and hide things in another way, if that isn't
   * null.
   */
  public record Step(boolean running, boolean rebuild, @Nullable Hiding hiding) {
    private static final int RUNNING = 1;
    private static final int REBUILD = 2;

    private static Step of(int bits) {
      Hiding hiding =
          switch (bits >> 2) {
            case 1 -> Hiding.CARD;
            case 2 -> Hiding.PROCESSOR;
            case 3 -> Hiding.OFF;
            default -> null;
          };
      return new Step((bits & RUNNING) != 0, (bits & REBUILD) != 0, hiding);
    }
  }

  /** Draws the land the way an earlier tuning found. */
  public static void restore(String saved) {
    byte[] text = saved.getBytes(StandardCharsets.UTF_8);
    NativeLibrary.run(() -> {
      RESTORE.invokeExact(MemorySegment.ofArray(text), text.length);
    });
  }

  /** Starts measuring. */
  public static void start(long now) {
    NativeLibrary.run(() -> {
      START.invokeExact(now);
    });
  }

  /** Gives up, as the world was left. */
  public static void stop() {
    NativeLibrary.run(() -> {
      STOP.invokeExact();
    });
  }

  /**
   * Called after every frame. {@code held}: the game is paused or in the background; {@code hides}:
   * hidden things should be left out at all; {@code cardMs}: how long the card takes for the land,
   * below 0 if that isn't known.
   */
  public static Step frame(long now, boolean held, boolean hides, double cardMs) {
    return Step.of(
        NativeLibrary.call(
            () -> (int) FRAME.invokeExact(now, held ? 1 : 0, hides ? 1 : 0, cardMs)));
  }

  /** Reads one of the texts. */
  public static String read(Text which) {
    int length = NativeLibrary.call(() -> (int) READ.invokeExact(which.code, TEXT, TEXT_BYTES));
    return new String(
        TEXT.asSlice(0L, length).toArray(ValueLayout.JAVA_BYTE), StandardCharsets.UTF_8);
  }
}
