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
   @Nullable
   private static Gpu instance;
   private static boolean tried;
   private final MemorySegment timingsOut = Arena.global().allocate(ValueLayout.JAVA_DOUBLE, TIMINGS);
   private final MemorySegment profilerOut = Arena.global().allocate(ValueLayout.JAVA_DOUBLE, PROFILER_DOUBLES);

   private Gpu() throws Throwable {
      byte[] buffer = new byte[NAMES_BYTES];
      int length = (int)GpuFunctions.FUNCTION_NAMES.invokeExact(MemorySegment.ofArray(buffer), buffer.length);
      String[] functions = new String(buffer, 0, length, StandardCharsets.UTF_8).split("\n");
      FunctionProvider provider = GL.getFunctionProvider();
      long[] addresses = Arrays.stream(functions).mapToLong(name -> provider == null ? 0L : provider.getFunctionAddress(name)).toArray();
      int result = (int)GpuFunctions.INIT.invokeExact(MemorySegment.ofArray(addresses), addresses.length);
      if (result != 0) {
         throw new IllegalStateException(result > 0 ? "OpenGL function missing: " + functions[result - 1] : "GL table mismatch");
      }
   }

   @Nullable
   public static Gpu get() {
      if (!tried) {
         tried = true;
         if (NativeCore.get() == null) {
            Thorium.LOGGER.warn("Thorium's GPU code is in the native core, which isn't available; Thorium rendering stays off");
            return null;
         }

         try {
            instance = new Gpu();
            Thorium.LOGGER.info("Thorium GPU backend ready (native core)");
         } catch (Throwable var2) {
            Thorium.LOGGER.error("Thorium GPU backend failed to start; Thorium rendering stays off", var2);
         }
      }

      return instance;
   }

   public static Gpu require() {
      Gpu gpu = get();
      if (gpu == null) {
         throw new IllegalStateException("Thorium GPU backend unavailable");
      } else {
         return gpu;
      }
   }

   public static MemorySegment ints(int ints) {
      return Arena.global().allocate(ValueLayout.JAVA_INT, ints);
   }

   public static MemorySegment floats(int floats) {
      return Arena.global().allocate(ValueLayout.JAVA_FLOAT, floats);
   }

   public String lastError() {
      try {
         byte[] buffer = new byte[65536];
         int n = (int)GpuFunctions.LAST_ERROR.invokeExact(MemorySegment.ofArray(buffer), buffer.length);
         return new String(buffer, 0, Math.min(n, buffer.length), StandardCharsets.UTF_8);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public int profilerBeginFrame(double[] out) {
      try {
         int n = (int)GpuFunctions.PROFILER_BEGIN.invokeExact(this.profilerOut);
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

   public int arenaCreate(long bytes, int textureFormat) {
      try {
         return (int)GpuFunctions.ARENA_CREATE.invokeExact(bytes, textureFormat);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public int arenaBuffer(int handle) {
      try {
         return (int)GpuFunctions.ARENA_BUFFER.invokeExact(handle);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public int arenaTexture(int handle) {
      try {
         return (int)GpuFunctions.ARENA_TEXTURE.invokeExact(handle);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void arenaGrow(int handle, long oldBytes, long newBytes) {
      try {
         GpuFunctions.ARENA_GROW.invokeExact(handle, oldBytes, newBytes);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void arenaGrowBegin(int handle, long newBytes) {
      try {
         GpuFunctions.ARENA_GROW_BEGIN.invokeExact(handle, newBytes);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   /** Copies up to {@code maxBytes} more into the bigger buffer; true once it has taken over. */
   public boolean arenaGrowStep(int handle, long maxBytes) {
      try {
         return (int)GpuFunctions.ARENA_GROW_STEP.invokeExact(handle, maxBytes) != 0;
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void arenaFill(int handle, long offsetUnits, long units, int unitBytes, int word) {
      try {
         GpuFunctions.ARENA_FILL.invokeExact(handle, offsetUnits, units, unitBytes, word);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void arenaUpload(int handle, long byteOffset, int[] data, int ints) {
      try {
         GpuFunctions.ARENA_UPLOAD_HEAP.invokeExact(handle, byteOffset, MemorySegment.ofArray(data), (ints * 4L));
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void arenaUpload(int handle, long byteOffset, long address, long bytes) {
      try {
         GpuFunctions.ARENA_UPLOAD.invokeExact(handle, byteOffset, MemorySegment.ofAddress(address), bytes);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void mirrorUpload(int handle, long byteOffset, int kind, long address, long units, int[] origin, float[] materials) {
      try {
         GpuFunctions.MIRROR_UPLOAD.invokeExact(
               handle,
               byteOffset,
               kind,
               MemorySegment.ofAddress(address),
               units,
               MemorySegment.ofArray(origin),
               MemorySegment.ofArray(materials),
               materials.length
            );
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void arenaDestroy(int handle) {
      try {
         GpuFunctions.ARENA_DESTROY.invokeExact(handle);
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
         int n = (int)GpuFunctions.RENDERER.invokeExact(MemorySegment.ofArray(buffer), buffer.length);
         return new String(buffer, 0, Math.min(n, buffer.length), StandardCharsets.UTF_8);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public int hizCapture(int depthTexture, int width, int height) {
      try {
         return (int)GpuFunctions.HIZ_CAPTURE.invokeExact(depthTexture, width, height);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public boolean hizPoll(float[] out, int[] info) {
      try {
         return (int)GpuFunctions.HIZ_POLL.invokeExact(MemorySegment.ofArray(out), out.length, MemorySegment.ofArray(info)) != 0;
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

   public boolean terrainCreate() {
      try {
         return (int)GpuFunctions.TERRAIN_CREATE.invokeExact() == 0;
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public boolean terrainCreateCulling() {
      try {
         return (int)GpuFunctions.TERRAIN_CREATE_CULLING.invokeExact() == 0;
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void terrainUploadCommands(long address, int ints) {
      try {
         GpuFunctions.TERRAIN_UPLOAD_COMMANDS.invokeExact(MemorySegment.ofAddress(address), ints);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void terrainCullingPrepare(int[] slots, int count, int slotCapacity, float[] viewProjection, double[] camera) {
      try {
         GpuFunctions.TERRAIN_CULLING_PREPARE.invokeExact(
               MemorySegment.ofArray(slots),
               count,
               slotCapacity,
               MemorySegment.ofArray(viewProjection),
               MemorySegment.ofArray(camera)
            );
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public int terrainRender(MemorySegment ints, MemorySegment floats, long commandsAddress, int commandInts, MemorySegment segments, int segmentCount) {
      try {
         return (int)GpuFunctions.TERRAIN_RENDER.invokeExact(
               ints,
               floats,
               MemorySegment.ofAddress(commandsAddress),
               commandInts,
               segments,
               segmentCount
            );
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void terrainDestroy() {
      try {
         GpuFunctions.TERRAIN_DESTROY.invokeExact();
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }
}
