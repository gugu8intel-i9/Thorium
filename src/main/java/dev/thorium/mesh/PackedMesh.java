package dev.thorium.mesh;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.lwjgl.system.MemoryUtil;

/** A mesh in one piece of memory outside Java's heap. */
final class PackedMesh {
  private final ByteBuffer data;
  private final SpriteContents[] animated;

  PackedMesh(ThoriumMesh mesh) {
    this.animated = mesh.animated;
    int ints = Long.BYTES / Integer.BYTES + 1 + mesh.translucentCentroids.length;
    for (int[][] part : parts(mesh)) {
      for (int[] array : part) {
        ints += array.length + 1;
      }
    }
    this.data = MemoryUtil.memAlloc(ints * Integer.BYTES);
    this.data.putLong(0, mesh.visibility);
    IntBuffer out = this.data.position(Long.BYTES).asIntBuffer();
    for (int[][] part : parts(mesh)) {
      for (int[] array : part) {
        out.put(array.length).put(array);
      }
    }
    out.put(mesh.translucentCentroids.length);
    for (float value : mesh.translucentCentroids) {
      out.put(Float.floatToRawIntBits(value));
    }
  }

  private static int[][][] parts(ThoriumMesh mesh) {
    return new int[][][] {mesh.gridDirCounts, mesh.grid, mesh.free};
  }

  int bytes() {
    return this.data.capacity();
  }

  ThoriumMesh unpack() {
    ThoriumMesh mesh = new ThoriumMesh();
    mesh.visibility = this.data.getLong(0);
    IntBuffer in = this.data.asIntBuffer();
    for (int[][] part : parts(mesh)) {
      for (int i = 0; i < part.length; i++) {
        part[i] = new int[in.get()];
        in.get(part[i]);
      }
    }
    mesh.translucentCentroids = new float[in.get()];
    FloatBuffer floats =
        this.data
            .slice(
                Long.BYTES + in.position() * Integer.BYTES,
                mesh.translucentCentroids.length * Float.BYTES)
            .order(this.data.order())
            .asFloatBuffer();
    floats.get(mesh.translucentCentroids);
    mesh.animated = this.animated;
    for (int layer = 0; layer < mesh.grid.length; layer++) {
      MeshBounds.countGroups(
          mesh.grid[layer], mesh.gridDirCounts[layer], mesh.gridGroupCounts[layer]);
    }
    MeshBounds.compute(mesh);
    return mesh;
  }

  void free() {
    MemoryUtil.memFree(this.data);
  }
}
