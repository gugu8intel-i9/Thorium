package dev.thorium.mesh;

import dev.thorium.config.ThoriumConfig;
import dev.thorium.world.SectionSnapshot;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import org.jspecify.annotations.Nullable;

/** Turns a section's blocks into a mesh. Any number of threads can use it at once. */
public final class ThoriumMesher {
  /** Draw every leaf face, skip those deep inside a tree, or keep only the outermost. */
  static final int ALL_LEAVES = 0;

  static final int SMART_LEAVES = 1;
  static final int OUTER_LEAVES_ONLY = 2;
  private static final long FAR_KEY = 0x5DEECE66DL;
  private final BlockStateTable table;
  private final ThreadLocal<Workspace> workspace;

  /** Where the textures and materials found on the way are registered. */
  public record Registries(SpriteRegistry sprites, MaterialRegistry materials) {}

  /** Minecraft's own sources for how blocks look. */
  public record Looks(
      BlockStateTable table,
      BlockColors colors,
      FluidStateModelSet fluids,
      boolean ambientOcclusion) {}

  private record Workspace(SectionGatherer gatherer, KernelRunner kernel) {}

  /** One for each way the world can look; kept until the settings change. */
  public ThoriumMesher(Looks looks, Registries registries) {
    this.table = looks.table;
    this.workspace =
        ThreadLocal.withInitial(() -> {
          ModelEncoder models = new ModelEncoder(registries.sprites, looks.ambientOcclusion);
          return new Workspace(
              new SectionGatherer(looks.table, looks.colors, looks.fluids, models),
              new KernelRunner(registries.materials));
        });
  }

  BlockStateTable table() {
    return this.table;
  }

  /**
   * Builds the mesh, or takes it from the cache if nothing has changed. {@code lod} makes the
   * simpler one for far away.
   */
  public ThoriumMesh build(
      SectionSnapshot snapshot, @Nullable MeshCache cache, long key, boolean lod) {
    Workspace work = this.workspace.get();
    snapshot.expand();
    boolean anythingToDraw = work.gatherer.read(snapshot);
    long hash = 0L;
    if (cache != null) {
      hash = MeshCache.hash(work.gatherer.scan.ids, work.gatherer.light) ^ (lod ? FAR_KEY : 0L);
      ThoriumMesh cached = cache.get(key, hash);
      if (cached != null) {
        // The cache keeps geometry only. Without this a far chunk looks wrong-sized forever and
        // rebuilds as you walk.
        cached.blockEntities = snapshot.blockEntities;
        cached.lod = lod;
        return cached;
      }
    }
    ThoriumMesh mesh = fresh(work, anythingToDraw, lod);
    mesh.blockEntities = snapshot.blockEntities;
    if (cache != null) {
      cache.put(key, hash, mesh);
    }
    return mesh;
  }

  private static ThoriumMesh fresh(Workspace work, boolean anythingToDraw, boolean lod) {
    ThoriumMesh mesh = new ThoriumMesh();
    mesh.lod = lod;
    mesh.visibility = BitVisGraph.compute(work.gatherer.scan.freeRows());
    if (anythingToDraw) {
      MeshInput input = work.gatherer.gather(leaves(lod));
      mesh.animated = work.gatherer.animatedSprites();
      work.kernel.run(input, work.gatherer.quadBound(), mesh);
    }
    MeshBounds.compute(mesh);
    return mesh;
  }

  private static int leaves(boolean lod) {
    if (lod) {
      return OUTER_LEAVES_ONLY;
    }
    return ThoriumConfig.get().smartLeaves ? SMART_LEAVES : ALL_LEAVES;
  }
}
