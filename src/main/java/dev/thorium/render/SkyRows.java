package dev.thorium.render;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;

/** Finds how far down the picture looks only at sky above a given height. */
public final class SkyRows {
   private static final int ROWS = 64;
   private static final int COLUMNS = 16;
   /** Degrees of slack, more than the angle can change between two tested points. */
   private static final double MARGIN = 0.5;

   private SkyRows() {
   }

   /**
    * How many pixel rows, counted from the bottom, can hold a direction at or below this angle (degrees above the horizon).
    * Uses the same view directions as Minecraft's sky layer shader.
    */
   public static int below(double angle, Matrix4fc projection, Matrix4fc view, int height) {
      Matrix4f inverse = new Matrix4f(projection).invert();
      if (!inverse.isFinite()) {
         return height;
      }
      double limit = Math.sin(Math.toRadians(Math.min(angle + MARGIN, 90.0)));
      Vector4f a = new Vector4f();
      Vector4f b = new Vector4f();
      int clear = -1;
      for (int row = 0; row <= ROWS; row++) {
         float y = 1.0F - 2.0F * row / ROWS;
         for (int column = 0; column <= COLUMNS; column++) {
            float x = 2.0F * column / COLUMNS - 1.0F;
            inverse.transform(a.set(x, y, 0.0F, 1.0F));
            inverse.transform(b.set(x, y, 1.0F, 1.0F));
            float dx = a.x / a.w - b.x / b.w;
            float dy = a.y / a.w - b.y / b.w;
            float dz = a.z / a.w - b.z / b.w;
            double up = view.m10() * dx + view.m11() * dy + view.m12() * dz;
            // Written so that anything that isn't a number counts as "can't leave it out".
            if (!(up > limit * Math.sqrt((double)dx * dx + dy * dy + dz * dz))) {
               return rowsLeft(clear, height);
            }
         }
         clear = row;
      }
      return 0;
   }

   private static int rowsLeft(int clear, int height) {
      return clear <= 0 ? height : Math.min(height, height - (int)((long)height * clear / ROWS) + 1);
   }
}
