package dev.thorium.gpu;

import dev.thorium.Thorium;
import dev.thorium.nativebridge.NativeCore;
import dev.thorium.nativebridge.NativeLibrary;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.FunctionProvider;

public final class Gpu {
  private static final int NAMES_BYTES = 16384;
  private static final int PROFILER_DOUBLES = 160;
  private static final int TIMINGS = 5;
  @Nullable private static Gpu instance;
  private static boolean tried;
  private final MemorySegment timingsOut =
      Arena.global().allocate(ValueLayout.JAVA_DOUBLE, TIMINGS);
  private final MemorySegment profilerOut =
      Arena.global().allocate(ValueLayout.JAVA_DOUBLE, PROFILER_DOUBLES);

  private Gpu() throws Throwable {
    byte[] buffer = new byte[NAMES_BYTES];
    int length =
        (int) GpuFunctions.FUNCTION_NAMES.invokeExact(MemorySegment.ofArray(buffer), buffer.length);
    String[] functions = new String(buffer, 0, length, StandardCharsets.UTF_8).split("\n");
    FunctionProvider provider = GL.getFunctionProvider();
    long[] addresses =
        Arrays.stream(functions)
            .mapToLong(name -> provider == null ? 0L : provider.getFunctionAddress(name))
            .toArray();
    int result =
        (int) GpuFunctions.INIT.invokeExact(MemorySegment.ofArray(addresses), addresses.length);
    if (result != 0) {
      throw new IllegalStateException(
          result > 0 ? "OpenGL function missing: " + functions[result - 1] : "GL table mismatch");
    }
  }

  @Nullable
  public static Gpu get() {
    if (!tried) {
      tried = true;
      if (NativeCore.get() == null) {
        Thorium.LOGGER.warn(
            "Thorium's GPU code is in the native core, which isn't available; Thorium rendering stays off");
        return null;
      }

      try {
        instance = new Gpu();
        Thorium.LOGGER.info("Thorium GPU backend ready (native core)");
      } catch (Throwable e) {
        Thorium.LOGGER.error("Thorium GPU backend failed to start; Thorium rendering stays off", e);
      }
    }

    return instance;
  }

  public static Gpu require() {
    Gpu gpu = get();
    if (gpu == null) {
      throw new IllegalStateException("Thorium GPU backend unavailable");
    }

    return gpu;
  }

  public String lastError() {
    try {
      byte[] buffer = new byte[65536];
      int n =
          (int) GpuFunctions.LAST_ERROR.invokeExact(MemorySegment.ofArray(buffer), buffer.length);
      return new String(buffer, 0, Math.min(n, buffer.length), StandardCharsets.UTF_8);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public int profilerBeginFrame(double[] out) {
    try {
      int n = (int) GpuFunctions.PROFILER_BEGIN.invokeExact(this.profilerOut);
      MemorySegment.copy(this.profilerOut, ValueLayout.JAVA_DOUBLE, 0L, out, 0, Math.abs(n) * 20);
      return n;
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void cpuTimings(double[] out) {
    try {
      GpuFunctions.CPU_TIMINGS.invokeExact(this.timingsOut);
      MemorySegment.copy(this.timingsOut, ValueLayout.JAVA_DOUBLE, 0L, out, 0, 5);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void flush() {
    try {
      GpuFunctions.FLUSH.invokeExact();
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void profilerMark(int point) {
    try {
      GpuFunctions.PROFILER_MARK.invokeExact(point);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public int[] getIntegers(int pname, int count) {
    int[] out = new int[count];

    try {
      GpuFunctions.GET_INTEGERS.invokeExact(pname, MemorySegment.ofArray(out), count);
      return out;
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public String renderer() {
    try {
      byte[] buffer = new byte[512];
      int n = (int) GpuFunctions.RENDERER.invokeExact(MemorySegment.ofArray(buffer), buffer.length);
      return new String(buffer, 0, Math.min(n, buffer.length), StandardCharsets.UTF_8);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public int hizCapture(int depthTexture, int width, int height) {
    try {
      return (int) GpuFunctions.HIZ_CAPTURE.invokeExact(depthTexture, width, height);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public boolean hizPoll(float[] out, int[] info) {
    try {
      return (int)
              GpuFunctions.HIZ_POLL.invokeExact(
                  MemorySegment.ofArray(out), out.length, MemorySegment.ofArray(info))
          != 0;
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void hizReset() {
    try {
      GpuFunctions.HIZ_RESET.invokeExact();
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }
}
