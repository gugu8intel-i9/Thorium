package dev.thorium.entity;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Entity face culling. Its 26.2 version read render-type internals that 26.4 rewrote; until it is ported, entity models
 * draw the vanilla way and these hooks only keep the stats line working.
 */
public final class FastCubes {
   public static long statFaces;
   public static long statSkipped;
   public static long statPrepareNanos;
   public static long statPrepares;

   private FastCubes() {
   }

   public static void setProjection(Matrix4f projection) {
   }

   public static void setModelView(Matrix4fc matrix) {
   }

   public static void beginLevel() {
   }

   public static void endLevel() {
   }
}
