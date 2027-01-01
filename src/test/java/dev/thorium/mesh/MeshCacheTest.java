package dev.thorium.mesh;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class MeshCacheTest {
  private static final long HASH = 42L;
  private final MeshCache cache = new MeshCache(10_000L);

  @AfterEach
  void freeMemory() {
    this.cache.clear();
  }

  private static ThoriumMesh mesh(int faces) {
    ThoriumMesh mesh = new ThoriumMesh();
    mesh.visibility = 99L;
    mesh.grid[ThoriumMesh.SOLID] = new int[faces * ThoriumMesh.GRID_INTS];
    mesh.gridDirCounts[ThoriumMesh.SOLID][Dir.DOWN] = faces;
    mesh.translucentCentroids = new float[] {1.0F, 2.0F, 3.0F};
    return mesh;
  }

  @Test
  void givesBackTheSameMesh() {
    ThoriumMesh mesh = mesh(3);
    this.cache.put(1L, HASH, mesh);
    ThoriumMesh found = this.cache.get(1L, HASH);
    assertNotNull(found);
    assertEquals(mesh.visibility, found.visibility);
    assertArrayEquals(mesh.grid, found.grid);
    assertArrayEquals(mesh.translucentCentroids, found.translucentCentroids);
  }

  @Test
  void ignoresMeshesMadeFromOtherBlocks() {
    this.cache.put(1L, HASH, mesh(3));
    assertNull(this.cache.get(1L, HASH + 1L));
    assertEquals(1L, this.cache.use().misses());
  }

  @Test
  void dropsTheLeastUsedWhenFull() {
    for (long key = 0; key < 100; key++) {
      this.cache.put(key, HASH, mesh(20));
      this.cache.get(0L, HASH);
    }
    assertNotNull(this.cache.get(0L, HASH));
    assertNull(this.cache.get(1L, HASH));
  }

  @Test
  void leavesOutMeshesThatWouldFillIt() {
    this.cache.put(1L, HASH, mesh(1000));
    assertEquals(0L, this.cache.use().bytes());
  }

  @Test
  void isEmptyOnceCleared() {
    this.cache.put(1L, HASH, mesh(3));
    this.cache.clear();
    assertEquals(0L, this.cache.use().bytes());
  }

  @Test
  void hashesBlocksAndLight() {
    long hash = MeshCache.hash(new int[] {1, 2}, new byte[] {3, 4});
    assertNotEquals(hash, MeshCache.hash(new int[] {2, 1}, new byte[] {3, 4}));
    assertNotEquals(hash, MeshCache.hash(new int[] {1, 2}, new byte[] {3, 5}));
  }
}
