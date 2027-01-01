package dev.thorium.world;

import dev.thorium.Thorium;
import dev.thorium.mesh.MeshCache;
import dev.thorium.mesh.ThoriumMesh;
import dev.thorium.mesh.ThoriumMesher;
import java.util.Arrays;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Turns sections into meshes on the builder threads. */
final class SectionBuilder {
  private final ClientLevel level;
  private final ThoriumMesher mesher;
  private final MeshCache cache;
  private final BuilderThreads threads;
  private final BuildStats stats = new BuildStats();
  private final Queue<Result> results = new ConcurrentLinkedQueue<>();
  private final Queue<Result> edited = new ConcurrentLinkedQueue<>();
  private final AtomicInteger inFlight = new AtomicInteger();
  private final AtomicBoolean failedOnce = new AtomicBoolean();
  private final AtomicBoolean closed = new AtomicBoolean();

  SectionBuilder(ClientLevel level, ThoriumMesher mesher, MeshCache cache, BuilderThreads threads) {
    this.level = level;
    this.mesher = mesher;
    this.cache = cache;
    this.threads = threads;
  }

  public record Result(ThoriumSection section, int version, ThoriumMesh mesh) {}

  BuildStats stats() {
    return this.stats;
  }

  int inFlight() {
    return this.inFlight.get();
  }

  void close() {
    this.closed.set(true);
  }

  /**
   * Copies the blocks now, on this thread: waiting for helpers that share the processor's cores
   * made some frames far longer.
   */
  void start(
      ThoriumSection section,
      Vec3 camera,
      boolean playerChanged,
      ConcurrentMap<SectionPos, SectionSource> sources) {
    int version = section.version;
    SectionSnapshot snapshot =
        SectionSnapshot.capture(
            this.level, SectionPos.of(section.chunkX, section.sectionY, section.chunkZ), sources);
    this.inFlight.incrementAndGet();
    Queue<Result> into = playerChanged ? this.edited : this.results;
    this.threads.run(
        playerChanged,
        () -> {
          if (!this.closed.get()) {
            ThoriumMesh mesh =
                CompletableFuture.supplyAsync(
                        () -> this.build(section, snapshot, camera), Runnable::run)
                    .exceptionally(e -> this.failed(section, e))
                    .join();
            into.add(new Result(section, version, mesh));
          }
        });
  }

  /**
   * Blocks the player changed always show at once; the rest of a burst is spread over the next
   * frames.
   */
  @Nullable Result next(long deadline) {
    Result result = this.edited.poll();
    if (result == null && System.nanoTime() < deadline) {
      result = this.results.poll();
    }
    if (result != null) {
      this.inFlight.decrementAndGet();
    }
    return result;
  }

  private ThoriumMesh build(ThoriumSection section, SectionSnapshot snapshot, Vec3 camera) {
    final long start = System.nanoTime();
    ThoriumMesh mesh = this.mesher.build(snapshot, this.cache, section.key, section.lodWanted);
    int translucent = mesh.freeQuads(ThoriumMesh.TRANSLUCENT);
    if (translucent > 0) {
      mesh.translucentOrder =
          TranslucentSorter.sort(mesh.translucentCentroids, translucent, section, camera);
      mesh.sortX = camera.x;
      mesh.sortY = camera.y;
      mesh.sortZ = camera.z;
    }
    this.stats.add(mesh, System.nanoTime() - start);
    return mesh;
  }

  /** A hole in the world is better than a crash. */
  private ThoriumMesh failed(ThoriumSection section, Throwable cause) {
    if (this.failedOnce.compareAndSet(false, true)) {
      Thorium.LOGGER.error(
          "Thorium failed to build section {} {} {}",
          section.chunkX,
          section.sectionY,
          section.chunkZ,
          cause);
    }
    return emptyMesh();
  }

  private static ThoriumMesh emptyMesh() {
    ThoriumMesh empty = new ThoriumMesh();
    Arrays.setAll(empty.grid, layer -> new int[0]);
    Arrays.setAll(empty.free, layer -> new int[0]);
    empty.visibility = ThoriumSection.ALL_VISIBLE;
    return empty;
  }
}
