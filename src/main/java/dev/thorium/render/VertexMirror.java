package dev.thorium.render;

/**
 * Tier C plain vertices, 32 bytes each. See the native mirror conversion.
 */
public final class VertexMirror {
   public static final int GRID_VERTEX_BYTES = 32;
   public static final int FREE_VERTEX_BYTES = 32;

   private VertexMirror() {
   }

   public static int mirrorUnitBytes(int kind) {
      return kind <= 1 ? 4 * GRID_VERTEX_BYTES : 2 * FREE_VERTEX_BYTES;
   }
}
