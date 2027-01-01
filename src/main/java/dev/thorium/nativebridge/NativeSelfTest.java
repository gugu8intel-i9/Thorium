package dev.thorium.nativebridge;

import dev.thorium.cull.CullParity;
import dev.thorium.mesh.BitVisGraph;
import dev.thorium.mesh.GreedyMerger;
import dev.thorium.mesh.MeshParity;
import dev.thorium.mesh.RadixSort;
import dev.thorium.world.NativeGraph;
import java.util.Arrays;
import java.util.Objects;
import java.util.Random;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** Checks at startup that the Rust code gives the same results as the Java code. */
final class NativeSelfTest {
   private static final int ROUNDS = 64;
   private static final int CELLS = 256;
   private static final int RECTANGLE_INTS = 5;
   private static final int ALL_FREE = 0xFFFF;

   private NativeSelfTest() {
   }

   /** Names the first part that differs, or null if all agree. */
   @Nullable
   static String run(NativeCore core) {
      return Stream.<Supplier<String>>of(
            () -> checkSmallParts(core),
            () -> sameAfterPacking(core) ? null : "lz4",
            () -> CullParity.check(core, 7L),
            () -> MeshParity.checkKernel(core, 11L),
            () -> NativeGraph.selfTest()
         )
         .map(Supplier::get)
         .filter(Objects::nonNull)
         .findFirst()
         .orElse(null);
   }

   @Nullable
   private static String checkSmallParts(NativeCore core) {
      Random random = new Random(42L);
      for (int round = 0; round < ROUNDS; round++) {
         if (!sameVisibility(core, random, round == 0)) {
            return "visgraph";
         }
         if (!sameMerge(core, random)) {
            return "greedy merge";
         }
         if (!sameOrder(core, random)) {
            return "radix sort";
         }
      }
      return null;
   }

   private static boolean sameVisibility(NativeCore core, Random random, boolean empty) {
      int[] free = new int[CELLS];
      Arrays.setAll(free, i -> empty ? ALL_FREE : random.nextInt(ALL_FREE + 1) | random.nextInt(ALL_FREE + 1));
      return core.visgraph(free) == BitVisGraph.computeJava(free);
   }

   private static boolean sameMerge(NativeCore core, Random random) {
      long[] keys = new long[CELLS];
      Arrays.setAll(keys, i -> random.nextInt(4) == 0 ? 0L : 1 + random.nextInt(3));
      int[] found = new int[CELLS * RECTANGLE_INTS];
      int length = core.greedyMerge(keys, found) * RECTANGLE_INTS;
      int[] expected = GreedyMerger.mergeJava(keys);
      return Arrays.equals(found, 0, length, expected, 0, expected.length);
   }

   private static boolean sameOrder(NativeCore core, Random random) {
      float[] distances = new float[1 + random.nextInt(500)];
      for (int i = 0; i < distances.length; i++) {
         distances[i] = random.nextFloat() * 1000.0F;
      }
      int[] sorted = new int[distances.length];
      core.radixSortDescending(distances, distances.length, sorted);
      return Arrays.equals(sorted, RadixSort.sortDescendingJava(distances, distances.length));
   }

   private static boolean sameAfterPacking(NativeCore core) {
      byte[] data = new byte[100_000];
      for (int i = 0; i < data.length; i++) {
         data[i] = (byte)(i % 13 + (i >> 9));
      }
      byte[] packed = core.lz4Compress(data, data.length);
      byte[] back = new byte[data.length];
      return packed != null && core.lz4Decompress(packed, packed.length, back) == data.length && Arrays.equals(data, back);
   }
}
