package dev.thorium.nativebridge;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.cull.DepthPyramid;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;

public final class NativeCore {
   private static final int ABI_VERSION = 11;
   private static final float[] NO_FLOATS = new float[1];
   private static final int[] NO_INTS = new int[1];
   @Nullable
   private static NativeCore instance;
   private static boolean tried;

   private NativeCore() {
   }

   @Nullable
   public static NativeCore get() {
      if (!tried) {
         tried = true;
         instance = load();
      }
      return instance;
   }

   @Nullable
   private static NativeCore load() {
      if (!ThoriumConfig.get().nativeCore || Boolean.getBoolean("thorium.noNative")) {
         Thorium.LOGGER.info("Thorium native core off, using Java code");
         return null;
      }
      try {
         int version = (int)CoreFunctions.ABI_VERSION.invokeExact();
         if (version != ABI_VERSION) {
            throw new IllegalStateException("native core ABI " + version + ", expected " + ABI_VERSION);
         }
         NativeCore core = new NativeCore();
         String problem = NativeSelfTest.run(core);
         if (problem != null) {
            Thorium.LOGGER.warn("Thorium native core gave different results than Java ({}), using Java code", problem);
            return null;
         }
         Thorium.LOGGER.info("Thorium native core loaded ({})", NativeLibrary.platform());
         return core;
      } catch (Throwable e) {
         Thorium.LOGGER.warn("Thorium native core could not be loaded, using Java code", e);
         return null;
      }
   }

   /** Asks the system to run the calling thread behind the game's own threads (Java's thread priorities do nothing on macOS and Linux). */
   public void backgroundThread() {
      try {
         CoreFunctions.BACKGROUND_THREAD.invokeExact();
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public long visgraph(int[] free) {
      try {
         return (long)CoreFunctions.VISGRAPH.invokeExact((MemorySegment)MemorySegment.ofArray(free));
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public int greedyMerge(long[] keys, int[] out) {
      try {
         return (int)CoreFunctions.GREEDY_MERGE.invokeExact((MemorySegment)MemorySegment.ofArray(keys), (MemorySegment)MemorySegment.ofArray(out));
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void setMergeFaces(boolean merge) {
      try {
         CoreFunctions.SET_MERGE_FACES.invokeExact((int)(merge ? 1 : 0));
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void radixSortDescending(float[] keys, int n, int[] out) {
      try {
         CoreFunctions.RADIX_SORT.invokeExact((MemorySegment)MemorySegment.ofArray(keys), (int)n, (MemorySegment)MemorySegment.ofArray(out));
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public int meshBlocks(
      int[] cells,
      int cellCount,
      int[] quads,
      int quadCount,
      int[] flags,
      byte[] light,
      float[] shade,
      int[] fluids,
      int fluidCount,
      int[] fluidGroup,
      float[] fluidHeight,
      int[] out,
      boolean lod
   ) {
      try {
         return (int)CoreFunctions.MESH_BLOCKS.invokeExact(
               (MemorySegment)MemorySegment.ofArray(cells),
               (int)cellCount,
               (MemorySegment)MemorySegment.ofArray(quads),
               (int)quadCount,
               (MemorySegment)MemorySegment.ofArray(flags),
               (MemorySegment)MemorySegment.ofArray(light),
               (MemorySegment)MemorySegment.ofArray(shade),
               (MemorySegment)MemorySegment.ofArray(fluids),
               (int)fluidCount,
               (MemorySegment)MemorySegment.ofArray(fluidGroup),
               (MemorySegment)MemorySegment.ofArray(fluidHeight),
               (MemorySegment)MemorySegment.ofArray(out),
               (int)out.length,
               (int)(lod ? 1 : 0)
            );
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public void pyramidBuild(float[] data, int[] widths, int[] heights, int[] offsets) {
      try {
         CoreFunctions.PYRAMID_BUILD.invokeExact(
               (MemorySegment)MemorySegment.ofArray(data),
               (int)data.length,
               (MemorySegment)MemorySegment.ofArray(widths),
               (MemorySegment)MemorySegment.ofArray(heights),
               (MemorySegment)MemorySegment.ofArray(offsets),
               (int)widths.length
            );
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   /** Draws block faces into a small depth picture; returns how many covered any pixel. */
   public int raster(float[] depth, int width, int height, float[] matrix, double[] camera, boolean zeroToOne, int[] sections, int[] starts, int count, int[] faces) {
      try {
         return (int)CoreFunctions.RASTER.invokeExact(
               (MemorySegment)MemorySegment.ofArray(depth),
               width,
               height,
               (MemorySegment)MemorySegment.ofArray(matrix),
               (MemorySegment)MemorySegment.ofArray(camera),
               (int)(zeroToOne ? 1 : 0),
               (MemorySegment)MemorySegment.ofArray(sections),
               (MemorySegment)MemorySegment.ofArray(starts),
               count,
               (MemorySegment)MemorySegment.ofArray(faces)
            );
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public int cullSectionsTight(
      @Nullable DepthPyramid pyramid, double[] params, int[] sections, float[] allBoxes, byte[] groupBoxes, float[] frustum, int count, long[] out
   ) {
      try {
         DepthPyramid.Levels l = pyramid == null ? null : pyramid.levels();
         return (int)CoreFunctions.CULL_SECTIONS_TIGHT.invokeExact(
               (MemorySegment)MemorySegment.ofArray(l == null ? NO_FLOATS : l.data()),
               (int)(l == null ? 0 : l.data().length),
               (MemorySegment)MemorySegment.ofArray(l == null ? NO_INTS : l.widths()),
               (MemorySegment)MemorySegment.ofArray(l == null ? NO_INTS : l.heights()),
               (MemorySegment)MemorySegment.ofArray(l == null ? NO_INTS : l.offsets()),
               (int)(l == null ? 0 : l.widths().length),
               (MemorySegment)MemorySegment.ofArray(l == null ? new float[16] : l.matrix()),
               (MemorySegment)MemorySegment.ofArray(params),
               (int)(l != null && l.zeroToOne() ? 1 : 0),
               (MemorySegment)MemorySegment.ofArray(sections),
               (MemorySegment)MemorySegment.ofArray(allBoxes),
               (MemorySegment)MemorySegment.ofArray(groupBoxes),
               (MemorySegment)MemorySegment.ofArray(frustum),
               (int)count,
               (MemorySegment)MemorySegment.ofArray(out)
            );
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public int cullSections(@Nullable DepthPyramid pyramid, double[] params, int[] sections, int count, byte[] out) {
      return cull(CoreFunctions.CULL_SECTIONS, pyramid, params, MemorySegment.ofArray(sections), count, out);
   }

   public int cullBoxes(DepthPyramid pyramid, double[] params, double[] boxes, int count, byte[] out) {
      return cull(CoreFunctions.CULL_BOXES, pyramid, params, MemorySegment.ofArray(boxes), count, out);
   }

   private static int cull(MethodHandle handle, @Nullable DepthPyramid pyramid, double[] params, MemorySegment items, int count, byte[] out) {
      try {
         DepthPyramid.Levels l = pyramid == null ? null : pyramid.levels();
         return (int)handle.invokeExact(
            (MemorySegment)MemorySegment.ofArray(l == null ? NO_FLOATS : l.data()),
            (int)(l == null ? 0 : l.data().length),
            (MemorySegment)MemorySegment.ofArray(l == null ? NO_INTS : l.widths()),
            (MemorySegment)MemorySegment.ofArray(l == null ? NO_INTS : l.heights()),
            (MemorySegment)MemorySegment.ofArray(l == null ? NO_INTS : l.offsets()),
            (int)(l == null ? 0 : l.widths().length),
            (MemorySegment)MemorySegment.ofArray(l == null ? new float[16] : l.matrix()),
            (MemorySegment)MemorySegment.ofArray(params),
            (int)(l != null && l.zeroToOne() ? 1 : 0),
            (MemorySegment)items,
            (int)count,
            (MemorySegment)MemorySegment.ofArray(out)
         );
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   @Nullable
   public byte[] lz4Compress(byte[] data, int length) {
      try {
         int bound = (int)CoreFunctions.LZ4_BOUND.invokeExact((int)length);
         byte[] out = new byte[bound];
         int n = (int)CoreFunctions.LZ4_COMPRESS.invokeExact((MemorySegment)MemorySegment.ofArray(data), (int)length, (MemorySegment)MemorySegment.ofArray(out), (int)bound);
         return n < 0 ? null : Arrays.copyOf(out, n);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }

   public int lz4Decompress(byte[] packed, int length, byte[] out) {
      try {
         return (int)CoreFunctions.LZ4_DECOMPRESS.invokeExact((MemorySegment)MemorySegment.ofArray(packed), (int)length, (MemorySegment)MemorySegment.ofArray(out), (int)out.length);
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }
   }
}
