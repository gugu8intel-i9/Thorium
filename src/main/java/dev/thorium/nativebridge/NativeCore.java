package dev.thorium.nativebridge;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.cull.CullParity;
import dev.thorium.cull.DepthPyramid;
import dev.thorium.mesh.BitVisGraph;
import dev.thorium.mesh.GreedyMerger;
import dev.thorium.mesh.MeshParity;
import dev.thorium.mesh.RadixSort;
import dev.thorium.world.NativeGraph;
import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.foreign.Linker.Option;
import java.lang.foreign.ValueLayout.OfInt;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import java.util.zip.CRC32C;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

public final class NativeCore {
   static final int ABI_VERSION = 7;
   private static final OfInt INT = ValueLayout.JAVA_INT;
   @Nullable
   private static NativeCore instance;
   private static boolean tried;
   private final MethodHandle visgraph;
   private final MethodHandle backgroundThread;
   private final MethodHandle greedyMerge;
   private final MethodHandle setMergeFaces;
   private final MethodHandle radixSort;
   public final MethodHandle graphWalk;
   private final MethodHandle lz4Compress;
   private final MethodHandle lz4Bound;
   private final MethodHandle lz4Decompress;
   private final MethodHandle pyramidBuild;
   private final MethodHandle raster;
   private final MethodHandle cullSections;
   private final MethodHandle cullSectionsTight;
   private final MethodHandle cullBoxes;
   private final MethodHandle meshBlocks;
   private final SymbolLookup lookup;
   private static final float[] NO_FLOATS = new float[1];
   private static final int[] NO_INTS = new int[1];

   public SymbolLookup lookup() {
      return this.lookup;
   }

   private NativeCore(SymbolLookup lookup) throws Throwable {
      this.lookup = lookup;
      Linker linker = Linker.nativeLinker();
      Option heap = Option.critical(true);
      MethodHandle abi = linker.downcallHandle(find(lookup, "thorium_abi_version"), FunctionDescriptor.of(INT));
      int version = (int)abi.invokeExact();
      if (version != 10) {
         throw new IllegalStateException("native core ABI " + version + ", expected 10");
      } else {
         this.backgroundThread = linker.downcallHandle(find(lookup, "thorium_background_thread"), FunctionDescriptor.ofVoid());
         this.visgraph = linker.downcallHandle(find(lookup, "thorium_visgraph"), FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS), heap);
         this.greedyMerge = linker.downcallHandle(
            find(lookup, "thorium_greedy_merge"), FunctionDescriptor.of(INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS), heap
         );
         this.setMergeFaces = linker.downcallHandle(find(lookup, "thorium_set_merge_faces"), FunctionDescriptor.ofVoid(INT));
         this.radixSort = linker.downcallHandle(
            find(lookup, "thorium_radix_sort_desc"), FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, INT, ValueLayout.ADDRESS), heap
         );
         this.graphWalk = linker.downcallHandle(
            find(lookup, "thorium_graph_walk"),
            FunctionDescriptor.of(
               INT,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               INT,
               ValueLayout.ADDRESS,
               INT,
               INT,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               INT,
               INT,
               ValueLayout.ADDRESS,
               INT
            ),
            heap
         );
         this.lz4Compress = linker.downcallHandle(
            find(lookup, "thorium_lz4_compress"), FunctionDescriptor.of(INT, ValueLayout.ADDRESS, INT, ValueLayout.ADDRESS, INT), heap
         );
         this.lz4Bound = linker.downcallHandle(find(lookup, "thorium_lz4_bound"), FunctionDescriptor.of(INT, INT));
         this.lz4Decompress = linker.downcallHandle(
            find(lookup, "thorium_lz4_decompress"), FunctionDescriptor.of(INT, ValueLayout.ADDRESS, INT, ValueLayout.ADDRESS, INT), heap
         );
         this.pyramidBuild = linker.downcallHandle(
            find(lookup, "thorium_pyramid_build"),
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, INT),
            heap
         );
         this.raster = linker.downcallHandle(
            find(lookup, "thorium_raster"),
            FunctionDescriptor.of(
               INT,
               ValueLayout.ADDRESS,
               INT,
               INT,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               INT,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               INT,
               ValueLayout.ADDRESS
            ),
            heap
         );
         FunctionDescriptor cull = FunctionDescriptor.of(
            INT,
            ValueLayout.ADDRESS,
            INT,
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            INT,
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            INT,
            ValueLayout.ADDRESS,
            INT,
            ValueLayout.ADDRESS
         );
         this.cullSections = linker.downcallHandle(find(lookup, "thorium_cull_sections"), cull, heap);
         this.cullSectionsTight = linker.downcallHandle(
            find(lookup, "thorium_cull_sections_tight"),
            FunctionDescriptor.of(
               INT,
               ValueLayout.ADDRESS,
               INT,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               INT,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               INT,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               INT,
               ValueLayout.ADDRESS
            ),
            heap
         );
         this.cullBoxes = linker.downcallHandle(find(lookup, "thorium_cull_boxes"), cull, heap);
         this.meshBlocks = linker.downcallHandle(
            find(lookup, "thorium_mesh_blocks"),
            FunctionDescriptor.of(
               INT,
               ValueLayout.ADDRESS,
               INT,
               ValueLayout.ADDRESS,
               INT,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               INT,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               ValueLayout.ADDRESS,
               INT,
               INT
            ),
            heap
         );
      }
   }

   private static MemorySegment find(SymbolLookup lookup, String name) {
      return lookup.find(name).orElseThrow(() -> new IllegalStateException("missing symbol " + name));
   }

   @Nullable
   public static NativeCore get() {
      if (!tried) {
         tried = true;
         instance = load();
      }

      return instance;
   }

   static String platform() {
      String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
      String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
      String a = !arch.equals("amd64") && !arch.equals("x86_64") ? (!arch.equals("aarch64") && !arch.equals("arm64") ? arch : "aarch64") : "x86_64";
      if (os.contains("mac")) {
         return "macos-" + a + "/libthorium_native.dylib";
      } else {
         return os.contains("win") ? "windows-" + a + "/thorium_native.dll" : "linux-" + a + "/libthorium_native.so";
      }
   }

   private static boolean configEnabled() {
      try {
         return ThoriumConfig.get().nativeCore;
      } catch (Throwable var1) {
         return true;
      }
   }

   private static Path nativeDir() {
      try {
         return FabricLoader.getInstance().getConfigDir().resolve("thorium-native");
      } catch (Throwable var1) {
         return Path.of(System.getProperty("java.io.tmpdir"), "thorium-native");
      }
   }

   @Nullable
   private static NativeCore load() {
      if (configEnabled() && !Boolean.getBoolean("thorium.noNative")) {
         String resource = "natives/" + platform();

         try {
            NativeCore var9;
            try (InputStream in = NativeCore.class.getClassLoader().getResourceAsStream(resource)) {
               if (in == null) {
                  Thorium.LOGGER.info("Thorium native core not built for this platform ({}), using Java code", resource);
                  return null;
               }

               byte[] bytes = in.readAllBytes();
               CRC32C crc = new CRC32C();
               crc.update(bytes);
               Path dir = nativeDir();
               Files.createDirectories(dir);
               String file = resource.substring(resource.lastIndexOf(47) + 1);
               Path path = dir.resolve(Long.toHexString(crc.getValue()) + "-" + file);
               if (!Files.exists(path) || Files.size(path) != bytes.length) {
                  Path temp = Files.createTempFile(dir, "thorium", ".tmp");
                  Files.write(temp, bytes);
                  Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
               }

               NativeCore core = new NativeCore(SymbolLookup.libraryLookup(path, Arena.global()));
               String problem = core.selfTest();
               if (problem != null) {
                  Thorium.LOGGER.warn("Thorium native core gave different results than Java ({}), using Java code", problem);
                  return null;
               }

               Thorium.LOGGER.info("Thorium native core loaded ({})", platform());
               var9 = core;
            }

            return var9;
         } catch (Throwable var12) {
            Thorium.LOGGER.warn("Thorium native core could not be loaded, using Java code", var12);
            return null;
         }
      } else {
         Thorium.LOGGER.info("Thorium native core off, using Java code");
         return null;
      }
   }

   @Nullable
   String selfTest() {
      Random random = new Random(42L);

      for (int round = 0; round < 64; round++) {
         int[] free = new int[256];

         for (int i = 0; i < 256; i++) {
            free[i] = round == 0 ? '\uffff' : random.nextInt(65536) | random.nextInt(65536);
         }

         if (this.visgraph(free) != BitVisGraph.computeJava(free)) {
            return "visgraph";
         }

         long[] keys = new long[256];

         for (int i = 0; i < 256; i++) {
            keys[i] = random.nextInt(4) == 0 ? 0L : 1 + random.nextInt(3);
         }

         int[] nativeRects = new int[1280];
         int n = this.greedyMerge(keys, nativeRects);
         int[] javaRects = GreedyMerger.mergeJava(keys);
         if (n * 5 != javaRects.length || !Arrays.equals(nativeRects, 0, n * 5, javaRects, 0, javaRects.length)) {
            return "greedy merge";
         }

         float[] distances = new float[1 + random.nextInt(500)];

         for (int i = 0; i < distances.length; i++) {
            distances[i] = random.nextFloat() * 1000.0F;
         }

         int[] sorted = new int[distances.length];
         this.radixSortDescending(distances, distances.length, sorted);
         if (!Arrays.equals(sorted, RadixSort.sortDescendingJava(distances, distances.length))) {
            return "radix sort";
         }
      }

      byte[] data = new byte[100000];

      for (int i = 0; i < data.length; i++) {
         data[i] = (byte)(i % 13 + (i >> 9));
      }

      byte[] packed = this.lz4Compress(data, data.length);
      byte[] back = new byte[data.length];
      if (packed != null && this.lz4Decompress(packed, packed.length, back) == data.length && Arrays.equals(data, back)) {
         String cull = CullParity.check(this, 7L);
         if (cull != null) {
            return cull;
         } else {
            String mesh = MeshParity.checkKernel(this, 11L);
            return mesh != null ? mesh : NativeGraph.selfTest(this);
         }
      } else {
         return "lz4";
      }
   }

   /** Asks the system to run the calling thread behind the game's own threads (Java's thread priorities do nothing on macOS and Linux). */
   public void backgroundThread() {
      try {
         this.backgroundThread.invokeExact();
      } catch (Throwable error) {
         throw new IllegalStateException(error);
      }
   }

   public long visgraph(int[] free) {
      try {
         return (long)this.visgraph.invokeExact((MemorySegment)MemorySegment.ofArray(free));
      } catch (Throwable var3) {
         throw new IllegalStateException(var3);
      }
   }

   public int greedyMerge(long[] keys, int[] out) {
      try {
         return (int)this.greedyMerge.invokeExact((MemorySegment)MemorySegment.ofArray(keys), (MemorySegment)MemorySegment.ofArray(out));
      } catch (Throwable var4) {
         throw new IllegalStateException(var4);
      }
   }

   public void setMergeFaces(boolean merge) {
      try {
         this.setMergeFaces.invokeExact((int)(merge ? 1 : 0));
      } catch (Throwable var3) {
         throw new IllegalStateException(var3);
      }
   }

   public void radixSortDescending(float[] keys, int n, int[] out) {
      try {
         this.radixSort.invokeExact((MemorySegment)MemorySegment.ofArray(keys), (int)n, (MemorySegment)MemorySegment.ofArray(out));
      } catch (Throwable var5) {
         throw new IllegalStateException(var5);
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
         return (int)this.meshBlocks
            .invokeExact(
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
      } catch (Throwable var14) {
         throw new IllegalStateException(var14);
      }
   }

   public void pyramidBuild(float[] data, int[] widths, int[] heights, int[] offsets) {
      try {
         this.pyramidBuild
            .invokeExact(
               (MemorySegment)MemorySegment.ofArray(data),
               (int)data.length,
               (MemorySegment)MemorySegment.ofArray(widths),
               (MemorySegment)MemorySegment.ofArray(heights),
               (MemorySegment)MemorySegment.ofArray(offsets),
               (int)widths.length
            );
      } catch (Throwable var6) {
         throw new IllegalStateException(var6);
      }
   }

   /** Draws block faces into a small depth picture; returns how many covered any pixel. */
   public int raster(float[] depth, int width, int height, float[] matrix, double[] camera, boolean zeroToOne, int[] sections, int[] starts, int count, int[] faces) {
      try {
         return (int)this.raster
            .invokeExact(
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
         throw new IllegalStateException(e);
      }
   }

   public int cullSectionsTight(
      @Nullable DepthPyramid pyramid, double[] params, int[] sections, float[] allBoxes, byte[] groupBoxes, float[] frustum, int count, long[] out
   ) {
      try {
         DepthPyramid.Levels l = pyramid == null ? null : pyramid.levels();
         return (int)this.cullSectionsTight
            .invokeExact(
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
      } catch (Throwable var10) {
         throw new IllegalStateException(var10);
      }
   }

   public int cullSections(@Nullable DepthPyramid pyramid, double[] params, int[] sections, int count, byte[] out) {
      return this.cull(this.cullSections, pyramid, params, MemorySegment.ofArray(sections), count, out);
   }

   public int cullBoxes(DepthPyramid pyramid, double[] params, double[] boxes, int count, byte[] out) {
      return this.cull(this.cullBoxes, pyramid, params, MemorySegment.ofArray(boxes), count, out);
   }

   private int cull(MethodHandle handle, @Nullable DepthPyramid pyramid, double[] params, MemorySegment items, int count, byte[] out) {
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
      } catch (Throwable var8) {
         throw new IllegalStateException(var8);
      }
   }

   @Nullable
   public byte[] lz4Compress(byte[] data, int length) {
      try {
         int bound = (int)this.lz4Bound.invokeExact((int)length);
         byte[] out = new byte[bound];
         int n = (int)this.lz4Compress
            .invokeExact((MemorySegment)MemorySegment.ofArray(data), (int)length, (MemorySegment)MemorySegment.ofArray(out), (int)bound);
         return n < 0 ? null : Arrays.copyOf(out, n);
      } catch (Throwable var6) {
         throw new IllegalStateException(var6);
      }
   }

   public int lz4Decompress(byte[] packed, int length, byte[] out) {
      try {
         return (int)this.lz4Decompress
            .invokeExact((MemorySegment)MemorySegment.ofArray(packed), (int)length, (MemorySegment)MemorySegment.ofArray(out), (int)out.length);
      } catch (Throwable var5) {
         throw new IllegalStateException(var5);
      }
   }
}
