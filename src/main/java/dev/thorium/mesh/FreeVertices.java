package dev.thorium.mesh;

/** Writes the corners of faces that don't fill a whole block side. */
final class FreeVertices {
  private final IntBuilder out;
  private final FloatBuilder centroids;
  private final boolean sorted;
  private final float originX;
  private final float originY;
  private final float originZ;

  /** {@code block} is a place in {@link Grid}, which starts one block outside the section. */
  FreeVertices(MeshOutput output, int layer, int[] block) {
    this.out = output.frees[layer];
    this.centroids = output.centroids;
    this.sorted = layer == ThoriumMesh.TRANSLUCENT;
    this.originX = block[0] - 1;
    this.originY = block[1] - 1;
    this.originZ = block[2] - 1;
  }

  /** The first half of a corner: where it is in the block, and its light. */
  void corner(float cx, float cy, float cz, int light) {
    this.out.add(
        QuadFormat.encodePosition(this.originX + cx)
            | QuadFormat.encodePosition(this.originY + cy) << 16);
    this.out.add(QuadFormat.encodePosition(this.originZ + cz) | light << 16);
  }

  /** The second half: its colour, and its place on the texture. */
  void look(int colour, float u, float v) {
    this.out.add(colour);
    this.out.add(QuadFormat.encodeUnorm(u) | QuadFormat.encodeUnorm(v) << 16);
  }

  /** After a face's corners: see-through faces are sorted by their middle. */
  void centre(float[] cornersX, float[] cornersY, float[] cornersZ) {
    if (this.sorted) {
      this.centroids.add(this.originX + middle(cornersX));
      this.centroids.add(this.originY + middle(cornersY));
      this.centroids.add(this.originZ + middle(cornersZ));
    }
  }

  private static float middle(float[] corners) {
    return (corners[0] + corners[1] + corners[2] + corners[3]) * 0.25F;
  }
}
