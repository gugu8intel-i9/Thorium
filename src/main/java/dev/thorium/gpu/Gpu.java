package dev.thorium.gpu;

import dev.thorium.Thorium;
import dev.thorium.nativebridge.NativeCore;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.foreign.Linker.Option;
import java.lang.foreign.ValueLayout.OfInt;
import java.lang.foreign.ValueLayout.OfLong;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.FunctionProvider;

public final class Gpu {
   private static final OfInt INT = ValueLayout.JAVA_INT;
   private static final OfLong LONG = ValueLayout.JAVA_LONG;
   private static final ValueLayout ADDR = ValueLayout.ADDRESS;
   @Nullable
   private static Gpu instance;
   private static boolean tried;
   private final MethodHandle lastError;
   private final MethodHandle profilerBegin;
   private final MethodHandle cpuTimings;
   private final MemorySegment timingsOut = Arena.global().allocate(ValueLayout.JAVA_DOUBLE, 5L);
   private final MethodHandle profilerMark;
   private final MethodHandle flush;
   private final MethodHandle arenaCreate;
   private final MethodHandle arenaBuffer;
   private final MethodHandle arenaTexture;
   private final MethodHandle arenaGrow;
   private final MethodHandle arenaGrowBegin;
   private final MethodHandle arenaGrowStep;
   private final MethodHandle arenaFill;
   private final MethodHandle arenaUpload;
   private final MethodHandle arenaUploadHeap;
   private final MethodHandle mirrorUpload;
   private final MethodHandle arenaDestroy;
   private final MethodHandle getIntegers;
   private final MethodHandle renderer;
   private final MethodHandle hizCapture;
   private final MethodHandle hizPoll;
   private final MethodHandle hizReset;
   private final MethodHandle terrainCreate;
   private final MethodHandle terrainCreateCulling;
   private final MethodHandle terrainUploadCommands;
   private final MethodHandle terrainCullingPrepare;
   private final MethodHandle terrainRender;
   private final MethodHandle terrainDestroy;
   private final MemorySegment profilerOut = Arena.global().allocate(ValueLayout.JAVA_DOUBLE, 160L);

   private Gpu(SymbolLookup lookup) throws Throwable {
      Linker linker = Linker.nativeLinker();
      Option heap = Option.critical(true);
      MethodHandle names = linker.downcallHandle(find(lookup, "thorium_gpu_function_names"), FunctionDescriptor.of(INT, ADDR, INT), heap);
      byte[] buffer = new byte[16384];
      int length = (int)names.invokeExact((MemorySegment)MemorySegment.ofArray(buffer), (int)buffer.length);
      String[] functions = new String(buffer, 0, length, StandardCharsets.UTF_8).split("\n");
      long[] addresses = new long[functions.length];
      FunctionProvider provider = GL.getFunctionProvider();

      for (int i = 0; i < functions.length; i++) {
         addresses[i] = provider == null ? 0L : provider.getFunctionAddress(functions[i]);
      }

      MethodHandle init = linker.downcallHandle(find(lookup, "thorium_gpu_init"), FunctionDescriptor.of(INT, ADDR, INT), heap);
      int result = (int)init.invokeExact((MemorySegment)MemorySegment.ofArray(addresses), (int)addresses.length);
      if (result != 0) {
         throw new IllegalStateException(result > 0 ? "OpenGL function missing: " + functions[result - 1] : "GL table mismatch");
      } else {
         this.lastError = linker.downcallHandle(find(lookup, "thorium_gpu_last_error"), FunctionDescriptor.of(INT, ADDR, INT), heap);
         this.cpuTimings = linker.downcallHandle(find(lookup, "thorium_gpu_cpu_timings"), FunctionDescriptor.ofVoid(ADDR));
         this.profilerBegin = linker.downcallHandle(find(lookup, "thorium_gpu_profiler_begin_frame"), FunctionDescriptor.of(INT, ADDR));
         this.profilerMark = linker.downcallHandle(find(lookup, "thorium_gpu_profiler_mark"), FunctionDescriptor.ofVoid(INT));
         this.flush = linker.downcallHandle(find(lookup, "thorium_gpu_flush"), FunctionDescriptor.ofVoid());
         this.arenaCreate = linker.downcallHandle(find(lookup, "thorium_arena_create"), FunctionDescriptor.of(INT, LONG, INT));
         this.arenaBuffer = linker.downcallHandle(find(lookup, "thorium_arena_buffer"), FunctionDescriptor.of(INT, INT));
         this.arenaTexture = linker.downcallHandle(find(lookup, "thorium_arena_texture"), FunctionDescriptor.of(INT, INT));
         this.arenaGrow = linker.downcallHandle(find(lookup, "thorium_arena_grow"), FunctionDescriptor.ofVoid(INT, LONG, LONG));
         this.arenaGrowBegin = linker.downcallHandle(find(lookup, "thorium_arena_grow_begin"), FunctionDescriptor.ofVoid(INT, LONG));
         this.arenaGrowStep = linker.downcallHandle(find(lookup, "thorium_arena_grow_step"), FunctionDescriptor.of(INT, INT, LONG));
         this.arenaFill = linker.downcallHandle(find(lookup, "thorium_arena_fill"), FunctionDescriptor.ofVoid(INT, LONG, LONG, INT, INT));
         FunctionDescriptor upload = FunctionDescriptor.ofVoid(INT, LONG, ADDR, LONG);
         this.arenaUpload = linker.downcallHandle(find(lookup, "thorium_arena_upload"), upload);
         this.mirrorUpload = linker.downcallHandle(
            find(lookup, "thorium_mirror_upload"), FunctionDescriptor.ofVoid(INT, LONG, INT, ADDR, LONG, ADDR, ADDR, INT), heap
         );
         this.arenaUploadHeap = linker.downcallHandle(find(lookup, "thorium_arena_upload"), upload, heap);
         this.arenaDestroy = linker.downcallHandle(find(lookup, "thorium_arena_destroy"), FunctionDescriptor.ofVoid(INT));
         this.getIntegers = linker.downcallHandle(find(lookup, "thorium_gpu_get_integers"), FunctionDescriptor.ofVoid(INT, ADDR, INT), heap);
         this.renderer = linker.downcallHandle(find(lookup, "thorium_gpu_renderer"), FunctionDescriptor.of(INT, ADDR, INT), heap);
         this.hizCapture = linker.downcallHandle(find(lookup, "thorium_hiz_capture"), FunctionDescriptor.of(INT, INT, INT, INT));
         this.hizPoll = linker.downcallHandle(find(lookup, "thorium_hiz_poll"), FunctionDescriptor.of(INT, ADDR, INT, ADDR), heap);
         this.hizReset = linker.downcallHandle(find(lookup, "thorium_hiz_reset"), FunctionDescriptor.ofVoid());
         this.terrainCreate = linker.downcallHandle(find(lookup, "thorium_terrain_create"), FunctionDescriptor.of(INT));
         this.terrainCreateCulling = linker.downcallHandle(find(lookup, "thorium_terrain_create_culling"), FunctionDescriptor.of(INT));
         this.terrainUploadCommands = linker.downcallHandle(find(lookup, "thorium_terrain_upload_commands"), FunctionDescriptor.ofVoid(ADDR, INT));
         this.terrainCullingPrepare = linker.downcallHandle(
            find(lookup, "thorium_terrain_culling_prepare"), FunctionDescriptor.ofVoid(ADDR, INT, INT, ADDR, ADDR), heap
         );
         this.terrainRender = linker.downcallHandle(find(lookup, "thorium_terrain_render"), FunctionDescriptor.of(INT, ADDR, ADDR, ADDR, INT, ADDR, INT));
         this.terrainDestroy = linker.downcallHandle(find(lookup, "thorium_terrain_destroy"), FunctionDescriptor.ofVoid());
      }
   }

   private static MemorySegment find(SymbolLookup lookup, String name) {
      return lookup.find(name).orElseThrow(() -> new IllegalStateException("missing symbol " + name));
   }

   @Nullable
   public static Gpu get() {
      if (!tried) {
         tried = true;
         NativeCore core = NativeCore.get();
         if (core == null) {
            Thorium.LOGGER.warn("Thorium's GPU code is in the native core, which isn't available; Thorium rendering stays off");
            return null;
         }

         try {
            instance = new Gpu(core.lookup());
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
      return Arena.global().allocate(INT, ints);
   }

   public static MemorySegment floats(int floats) {
      return Arena.global().allocate(ValueLayout.JAVA_FLOAT, floats);
   }

   private static IllegalStateException fail(Throwable t) {
      return t instanceof IllegalStateException e ? e : new IllegalStateException(t);
   }

   public String lastError() {
      try {
         byte[] buffer = new byte[65536];
         int n = (int)this.lastError.invokeExact((MemorySegment)MemorySegment.ofArray(buffer), (int)buffer.length);
         return new String(buffer, 0, Math.min(n, buffer.length), StandardCharsets.UTF_8);
      } catch (Throwable var3) {
         throw fail(var3);
      }
   }

   public int profilerBeginFrame(double[] out) {
      try {
         int n = (int)this.profilerBegin.invokeExact((MemorySegment)this.profilerOut);
         MemorySegment.copy(this.profilerOut, ValueLayout.JAVA_DOUBLE, 0L, out, 0, Math.abs(n) * 20);
         return n;
      } catch (Throwable var3) {
         throw fail(var3);
      }
   }

   public void cpuTimings(double[] out) {
      try {
         this.cpuTimings.invokeExact((MemorySegment)this.timingsOut);
         MemorySegment.copy(this.timingsOut, ValueLayout.JAVA_DOUBLE, 0L, out, 0, 5);
      } catch (Throwable var3) {
         throw fail(var3);
      }
   }

   public void flush() {
      try {
         this.flush.invokeExact();
      } catch (Throwable var2) {
         throw fail(var2);
      }
   }

   public void profilerMark(int point) {
      try {
         this.profilerMark.invokeExact((int)point);
      } catch (Throwable var3) {
         throw fail(var3);
      }
   }

   public int arenaCreate(long bytes, int textureFormat) {
      try {
         return (int)this.arenaCreate.invokeExact((long)bytes, (int)textureFormat);
      } catch (Throwable var5) {
         throw fail(var5);
      }
   }

   public int arenaBuffer(int handle) {
      try {
         return (int)this.arenaBuffer.invokeExact((int)handle);
      } catch (Throwable var3) {
         throw fail(var3);
      }
   }

   public int arenaTexture(int handle) {
      try {
         return (int)this.arenaTexture.invokeExact((int)handle);
      } catch (Throwable var3) {
         throw fail(var3);
      }
   }

   public void arenaGrow(int handle, long oldBytes, long newBytes) {
      try {
         this.arenaGrow.invokeExact((int)handle, (long)oldBytes, (long)newBytes);
      } catch (Throwable var7) {
         throw fail(var7);
      }
   }

   public void arenaGrowBegin(int handle, long newBytes) {
      try {
         this.arenaGrowBegin.invokeExact((int)handle, (long)newBytes);
      } catch (Throwable var7) {
         throw fail(var7);
      }
   }

   /** Copies up to {@code maxBytes} more into the bigger buffer; true once it has taken over. */
   public boolean arenaGrowStep(int handle, long maxBytes) {
      try {
         return (int)this.arenaGrowStep.invokeExact((int)handle, (long)maxBytes) != 0;
      } catch (Throwable var7) {
         throw fail(var7);
      }
   }

   public void arenaFill(int handle, long offsetUnits, long units, int unitBytes, int word) {
      try {
         this.arenaFill.invokeExact((int)handle, (long)offsetUnits, (long)units, (int)unitBytes, (int)word);
      } catch (Throwable var9) {
         throw fail(var9);
      }
   }

   public void arenaUpload(int handle, long byteOffset, int[] data, int ints) {
      try {
         this.arenaUploadHeap.invokeExact((int)handle, (long)byteOffset, (MemorySegment)MemorySegment.ofArray(data), (long)(ints * 4L));
      } catch (Throwable var7) {
         throw fail(var7);
      }
   }

   public void arenaUpload(int handle, long byteOffset, long address, long bytes) {
      try {
         this.arenaUpload.invokeExact((int)handle, (long)byteOffset, (MemorySegment)MemorySegment.ofAddress(address), (long)bytes);
      } catch (Throwable var9) {
         throw fail(var9);
      }
   }

   public void mirrorUpload(int handle, long byteOffset, int kind, long address, long units, int[] origin, float[] materials) {
      try {
         this.mirrorUpload
            .invokeExact(
               (int)handle,
               (long)byteOffset,
               (int)kind,
               (MemorySegment)MemorySegment.ofAddress(address),
               (long)units,
               (MemorySegment)MemorySegment.ofArray(origin),
               (MemorySegment)MemorySegment.ofArray(materials),
               (int)materials.length
            );
      } catch (Throwable var12) {
         throw fail(var12);
      }
   }

   public void arenaDestroy(int handle) {
      try {
         this.arenaDestroy.invokeExact((int)handle);
      } catch (Throwable var3) {
         throw fail(var3);
      }
   }

   public int[] getIntegers(int pname, int count) {
      int[] out = new int[count];

      try {
         this.getIntegers.invokeExact((int)pname, (MemorySegment)MemorySegment.ofArray(out), (int)count);
         return out;
      } catch (Throwable var5) {
         throw fail(var5);
      }
   }

   public String renderer() {
      try {
         byte[] buffer = new byte[512];
         int n = (int)this.renderer.invokeExact((MemorySegment)MemorySegment.ofArray(buffer), (int)buffer.length);
         return new String(buffer, 0, Math.min(n, buffer.length), StandardCharsets.UTF_8);
      } catch (Throwable var3) {
         throw fail(var3);
      }
   }

   public int hizCapture(int depthTexture, int width, int height) {
      try {
         return (int)this.hizCapture.invokeExact((int)depthTexture, (int)width, (int)height);
      } catch (Throwable var5) {
         throw fail(var5);
      }
   }

   public boolean hizPoll(float[] out, int[] info) {
      try {
         return (int)this.hizPoll.invokeExact((MemorySegment)MemorySegment.ofArray(out), (int)out.length, (MemorySegment)MemorySegment.ofArray(info)) != 0;
      } catch (Throwable var4) {
         throw fail(var4);
      }
   }

   public void hizReset() {
      try {
         this.hizReset.invokeExact();
      } catch (Throwable var2) {
         throw fail(var2);
      }
   }

   public boolean terrainCreate() {
      try {
         return (int)this.terrainCreate.invokeExact() == 0;
      } catch (Throwable var2) {
         throw fail(var2);
      }
   }

   public boolean terrainCreateCulling() {
      try {
         return (int)this.terrainCreateCulling.invokeExact() == 0;
      } catch (Throwable var2) {
         throw fail(var2);
      }
   }

   public void terrainUploadCommands(long address, int ints) {
      try {
         this.terrainUploadCommands.invokeExact((MemorySegment)MemorySegment.ofAddress(address), (int)ints);
      } catch (Throwable var5) {
         throw fail(var5);
      }
   }

   public void terrainCullingPrepare(int[] slots, int count, int slotCapacity, float[] viewProjection, double[] camera) {
      try {
         this.terrainCullingPrepare
            .invokeExact(
               (MemorySegment)MemorySegment.ofArray(slots),
               (int)count,
               (int)slotCapacity,
               (MemorySegment)MemorySegment.ofArray(viewProjection),
               (MemorySegment)MemorySegment.ofArray(camera)
            );
      } catch (Throwable var7) {
         throw fail(var7);
      }
   }

   public int terrainRender(MemorySegment ints, MemorySegment floats, long commandsAddress, int commandInts, MemorySegment segments, int segmentCount) {
      try {
         return (int)this.terrainRender
            .invokeExact(
               (MemorySegment)ints,
               (MemorySegment)floats,
               (MemorySegment)MemorySegment.ofAddress(commandsAddress),
               (int)commandInts,
               (MemorySegment)segments,
               (int)segmentCount
            );
      } catch (Throwable var9) {
         throw fail(var9);
      }
   }

   public void terrainDestroy() {
      try {
         this.terrainDestroy.invokeExact();
      } catch (Throwable var2) {
         throw fail(var2);
      }
   }
}
