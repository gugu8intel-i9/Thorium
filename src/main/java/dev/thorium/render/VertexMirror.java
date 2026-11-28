package dev.thorium.render;

public final class VertexMirror {
   public static final int VERTEX_BYTES = 32;

   private VertexMirror() {
   }

   public static int mirrorUnitBytes(int kind) {
      return (kind <= 1 ? 4 : 2) * 32;
   }
}
