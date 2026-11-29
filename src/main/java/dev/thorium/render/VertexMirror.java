package dev.thorium.render;

/**
 * Tier C plain vertices. Block faces (grid kinds) use 36 bytes so merged faces can repeat their texture; everything else
 * uses 32 bytes. See the native mirror conversion.
 */
public final class VertexMirror {
   public static final int GRID_VERTEX_BYTES = 36;
   public static final int FREE_VERTEX_BYTES = 32;

   private VertexMirror() {
   }

   public static int mirrorUnitBytes(int kind) {
      return kind <= 1 ? 4 * GRID_VERTEX_BYTES : 2 * FREE_VERTEX_BYTES;
   }
}
