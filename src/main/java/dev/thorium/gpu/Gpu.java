package dev.thorium.gpu;

import dev.thorium.Thorium;
import dev.thorium.nativebridge.NativeCore;
import dev.thorium.nativebridge.NativeLibrary;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.FunctionProvider;

/** The native core's side of the graphics card. Only for the thread that draws. */
public final class Gpu {
  private static final int NAMES_BYTES = 16384;
  private static final int PROFILER_DOUBLES = 160;
  private static final int DOUBLES_PER_PART = 20;
  private static final int TIMINGS = 5;
  private static final int ERROR_BYTES = 65_536;
  private static final int RENDERER_BYTES = 512;
  @Nullable private static Gpu instance;
  private static boolean tried;
  private final MemorySegment timingsOut =
      Arena.global().allocate(ValueLayout.JAVA_DOUBLE, TIMINGS);
  private final MemorySegment profilerOut =
      Arena.global().allocate(ValueLayout.JAVA_DOUBLE, PROFILER_DOUBLES);

  private Gpu() {
    byte[] buffer = new byte[NAMES_BYTES];
    int length =
        NativeLibrary.call(() ->
            (int)
                GpuFunctions.FUNCTION_NAMES.invokeExact(
                    MemorySegment.ofArray(buffer), buffer.length));
    String[] functions = new String(buffer, 0, length, StandardCharsets.UTF_8).split("\n");
    FunctionProvider provider = GL.getFunctionProvider();
    long[] addresses =
        Arrays.stream(functions)
            .mapToLong(name -> provider == null ? 0L : provider.getFunctionAddress(name))
            .toArray();
    int result =
        NativeLibrary.call(() ->
            (int)
                GpuFunctions.INIT.invokeExact(MemorySegment.ofArray(addresses), addresses.length));
    if (result != 0) {
      throw new IllegalStateException(
          result > 0 ? "OpenGL function missing: " + functions[result - 1] : "GL table mismatch");
    }
  }

  /** Null if drawing with Thorium isn't possible. */
  @Nullable
  public static Gpu get() {
    if (!tried) {
      tried = true;
      if (NativeCore.get() == null) {
        Thorium.LOGGER.warn(
            "Thorium's GPU code is in the native core, which isn't available;"
                + " Thorium rendering stays off");
        return null;
      }

      try {
        instance = new Gpu();
        Thorium.LOGGER.info("Thorium GPU backend ready (native core)");
      } catch (IllegalStateException | LinkageError e) {
        Thorium.LOGGER.error("Thorium GPU backend failed to start; Thorium rendering stays off", e);
      }
    }

    return instance;
  }

  /** For places only reached once drawing works. */
  public static Gpu require() {
    Gpu gpu = get();
    if (gpu == null) {
      throw new IllegalStateException("Thorium GPU backend unavailable");
    }

    return gpu;
  }

  /** What went wrong last, in the driver's words. */
  public String lastError() {
    return text(GpuFunctions.LAST_ERROR, ERROR_BYTES);
  }

  private static String text(MethodHandle function, int most) {
    byte[] buffer = new byte[most];
    int length =
        NativeLibrary.call(
            () -> (int) function.invokeExact(MemorySegment.ofArray(buffer), buffer.length));
    return new String(buffer, 0, Math.min(length, most), StandardCharsets.UTF_8);
  }

  /** Starts timing a frame; fills in the last times and returns how many parts they have. */
  public int profilerBeginFrame(double[] out) {
    int parts =
        NativeLibrary.call(() -> (int) GpuFunctions.PROFILER_BEGIN.invokeExact(this.profilerOut));
    int numbers = Math.abs(parts) * DOUBLES_PER_PART;
    MemorySegment.copy(this.profilerOut, ValueLayout.JAVA_DOUBLE, 0L, out, 0, numbers);
    return parts;
  }

  /** How long the processor took for each step of the drawing. */
  public void cpuTimings(double[] out) {
    NativeLibrary.run(() -> {
      GpuFunctions.CPU_TIMINGS.invokeExact(this.timingsOut);
    });
    MemorySegment.copy(this.timingsOut, ValueLayout.JAVA_DOUBLE, 0L, out, 0, TIMINGS);
  }

  /** Has the driver start on what it was given. */
  public void flush() {
    NativeLibrary.run(() -> {
      GpuFunctions.FLUSH.invokeExact();
    });
  }

  /** What is drawn from now on counts towards this part. */
  public void profilerMark(int point) {
    NativeLibrary.run(() -> {
      GpuFunctions.PROFILER_MARK.invokeExact(point);
    });
  }

  /** Asks the driver for some numbers. */
  public int[] getIntegers(int pname, int count) {
    int[] out = new int[count];
    NativeLibrary.run(() -> {
      GpuFunctions.GET_INTEGERS.invokeExact(pname, MemorySegment.ofArray(out), count);
    });
    return out;
  }

  /** The graphics card's name. */
  public String renderer() {
    return text(GpuFunctions.RENDERER, RENDERER_BYTES);
  }

  /** Starts reading back how far away everything is; returns which reading it is, or below 0. */
  public int hizCapture(int depthTexture, int width, int height) {
    return NativeLibrary.call(
        () -> (int) GpuFunctions.HIZ_CAPTURE.invokeExact(depthTexture, width, height));
  }

  /** Takes a finished reading, if there is one. */
  public boolean hizPoll(float[] out, int[] info) {
    return NativeLibrary.call(() ->
        (int)
            GpuFunctions.HIZ_POLL.invokeExact(
                MemorySegment.ofArray(out), out.length, MemorySegment.ofArray(info)))
        != 0;
  }

  /** Forgets every reading under way. */
  public void hizReset() {
    NativeLibrary.run(() -> {
      GpuFunctions.HIZ_RESET.invokeExact();
    });
  }
}
