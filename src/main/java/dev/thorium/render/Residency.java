package dev.thorium.render;

import dev.thorium.world.ThoriumSection;
import java.util.Arrays;
import java.util.List;

public final class Residency {
   private static final long RESTORE_BYTES_PER_FRAME = 16777216L;

   private Residency() {
   }

   public static void update(TerrainStorage storage, List<ThoriumSection> visible, double camX, double camY, double camZ) {
      storage.beginFrame(visible, camX, camY, camZ);
      if (storage.evictedCount() != 0) {
         long budget = 16777216L;

         for (ThoriumSection section : visible) {
            if (section.ramCopy != null && section.slot < 0) {
               if (!storage.restore(section, camX, camY, camZ)) {
                  break;
               }

               budget -= section.vramBytes;
               if (budget <= 0L) {
                  break;
               }
            }
         }
      }
   }

   public static int[] pickVictims(double[] distances, long[] sizes, int count, long bytes) {
      Integer[] order = new Integer[count];

      for (int i = 0; i < count; i++) {
         order[i] = i;
      }

      Arrays.sort(order, (a, b) -> Double.compare(distances[b], distances[a]));
      int picked = 0;

      for (long freed = 0L; picked < count && freed < bytes; picked++) {
         freed += sizes[order[picked]];
      }

      int[] result = new int[picked];

      for (int i = 0; i < picked; i++) {
         result[i] = order[i];
      }

      return result;
   }
}
