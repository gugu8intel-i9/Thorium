package dev.thorium.world;

import dev.thorium.mesh.RadixSort;
import dev.thorium.mesh.ThoriumMesh;
import dev.thorium.render.TerrainStorage;
import java.util.Collection;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.world.phys.Vec3;

/** Keeps see-through faces sorted from far to near as the camera moves. */
public final class TranslucentSorter {
  private static final int SORTS_PER_FRAME = 8;
  private static final double HALF = 8.0;
  private static final double CLOSE = 24.0 * 24.0;
  private static final double NEAR = 48.0 * 48.0;
  private final SectionMap sections;
  private final TerrainStorage storage;
  private final BuilderThreads threads;
  private final Queue<Sorted> results = new ConcurrentLinkedQueue<>();

  TranslucentSorter(SectionMap sections, TerrainStorage storage, BuilderThreads threads) {
    this.sections = sections;
    this.storage = storage;
    this.threads = threads;
  }

  private static final class Sorted {
    private final ThoriumSection section;
    private final int[] order;

    Sorted(ThoriumSection section, int[] order) {
      this.section = section;
      this.order = order;
    }
  }

  /** The order to draw a section's faces in, seen from the camera. */
  public static int[] sort(float[] centroids, int quads, ThoriumSection section, Vec3 camera) {
    float x = (float) (camera.x - section.minBlockX());
    float y = (float) (camera.y - section.minBlockY());
    float z = (float) (camera.z - section.minBlockZ());
    float[] distances = new float[quads];
    for (int i = 0; i < quads; i++) {
      float dx = centroids[i * 3] - x;
      float dy = centroids[i * 3 + 1] - y;
      float dz = centroids[i * 3 + 2] - z;
      distances[i] = dx * dx + dy * dy + dz * dz;
    }
    return RadixSort.sortDescending(distances, quads);
  }

  void schedule(Vec3 camera, Collection<ThoriumSection> visible) {
    int budget = SORTS_PER_FRAME;
    for (ThoriumSection section : visible) {
      if (budget == 0) {
        return;
      }
      if (needsSort(section, camera)) {
        budget--;
        section.sortX = camera.x;
        section.sortY = camera.y;
        section.sortZ = camera.z;
        section.sortQueued = true;
        float[] centroids = section.translucentCentroids;
        int quads = section.freeQuads[ThoriumMesh.TRANSLUCENT];
        this.threads.run(
            true,
            () -> this.results.add(new Sorted(section, sort(centroids, quads, section, camera))));
      }
    }
  }

  private static boolean needsSort(ThoriumSection section, Vec3 camera) {
    if (section.freeQuads[ThoriumMesh.TRANSLUCENT] == 0
        || section.sortQueued
        || section.flatTranslucent
        || section.translucentCentroids == null) {
      return false;
    }
    if (Double.isNaN(section.sortX)) {
      return true;
    }
    double distance =
        camera.distanceToSqr(
            section.minBlockX() + HALF, section.minBlockY() + HALF, section.minBlockZ() + HALF);
    double allowed = distance < CLOSE ? 1.0 : distance < NEAR ? 16.0 : 64.0;
    return camera.distanceToSqr(section.sortX, section.sortY, section.sortZ) >= allowed;
  }

  void apply(long deadline) {
    Sorted sorted;
    while (System.nanoTime() < deadline && (sorted = this.results.poll()) != null) {
      ThoriumSection section = sorted.section;
      section.sortQueued = false;
      boolean current = this.sections.holds(section) && section.hasGeometry();
      if (current && section.freeQuads[ThoriumMesh.TRANSLUCENT] == sorted.order.length) {
        this.storage.uploadIndices(section, sorted.order);
      }
    }
  }
}
