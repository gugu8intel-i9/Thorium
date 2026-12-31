package dev.thorium.client;

import net.minecraft.util.Util;

/** Counts presses over the last second. */
public final class Clicks {
   public static final Clicks LEFT = new Clicks();
   public static final Clicks RIGHT = new Clicks();
   private static final long WINDOW_MS = 1000;
   private final long[] times = new long[64];
   private int next;

   private Clicks() {
   }

   public void press() {
      this.times[this.next++ & this.times.length - 1] = Util.getMillis();
   }

   public int perSecond() {
      long since = Util.getMillis() - WINDOW_MS;
      int count = 0;
      for (long time : this.times) {
         if (time > since && time != 0) {
            count++;
         }
      }
      return count;
   }
}
