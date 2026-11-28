package dev.thorium.misc;

import java.util.Locale;

public final class FrameProfiler {
   public static final int TICK = 0;
   public static final int PREPARE = 1;
   public static final int WORLD = 2;
   public static final int TERRAIN = 3;
   public static final int RENDER = 4;
   public static final int PRESENT = 5;
   private static final int PHASES = 7;
   private static final String[] NAMES = new String[]{"game tick", "prepare frame", "world", "Thorium terrain", "", "present/driver wait"};
   private static final long[] started = new long[7];
   private static final long[] frame = new long[7];
   private static final double[] average = new double[7];
   private static long lastFrame;
   private static double averageFrame;

   private FrameProfiler() {
   }

   public static void begin(int phase) {
      started[phase] = System.nanoTime();
   }

   public static void end(int phase) {
      if (started[phase] != 0L) {
         frame[phase] = frame[phase] + (System.nanoTime() - started[phase]);
         started[phase] = 0L;
      }
   }

   public static void endFrame() {
      long now = System.nanoTime();
      if (lastFrame != 0L) {
         averageFrame = smooth(averageFrame, now - lastFrame);
      }

      lastFrame = now;

      for (int i = 0; i < 7; i++) {
         average[i] = smooth(average[i], frame[i]);
         frame[i] = 0L;
      }
   }

   private static double smooth(double current, double sample) {
      return current == 0.0 ? sample : current + (sample - current) * 0.05;
   }

   public static double ms(int phase) {
      return average[phase] / 1000000.0;
   }

   public static String tips() {
      boolean gpuBound = GpuProfiler.available() && GpuProfiler.gpuFrameMs >= GpuProfiler.cpuFrameMs * 0.85 || ms(5) > averageFrame / 1000000.0 * 0.35;
      if (gpuBound) {
         return "Tip: the graphics card is the limit. Clouds Fast or Off, Biome Blend off and a lower render distance save the most here.";
      } else {
         return ms(0) + ms(1) > averageFrame / 1000000.0 * 0.4
            ? "Tip: game logic and entities are the limit. Lower Entity Distance and Simulation Distance, and fewer mobs in view."
            : "";
      }
   }

   public static String summary() {
      double hud = Math.max(0.0, ms(4) - ms(2));
      double other = Math.max(0.0, averageFrame / 1000000.0 - ms(0) - ms(1) - ms(4) - ms(5));
      return String.format(
         Locale.ROOT,
         "CPU per frame %.2f ms: %s %.2f, %s %.2f, %s %.2f (%s %.2f), HUD %.2f, %s %.2f, other %.2f",
         averageFrame / 1000000.0,
         NAMES[0],
         ms(0),
         NAMES[1],
         ms(1),
         NAMES[2],
         ms(2),
         NAMES[3],
         ms(3),
         hud,
         NAMES[5],
         ms(5),
         other
      );
   }
}
