package dev.thorium.mesh;

import dev.thorium.config.ThoriumConfig;
import dev.thorium.nativebridge.Builds;
import dev.thorium.world.SectionSnapshot;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.block.FluidStateModelSet;

/** Has sections turned into meshes. Any number of threads can use it at once. */
public final class ThoriumMesher {
  /** Draw every leaf face, skip those deep inside a tree, or keep only the outermost. */
  static final int ALL_LEAVES = 0;

  static final int SMART_LEAVES = 1;
  static final int OUTER_LEAVES_ONLY = 2;
  private final SpriteRegistry sprites;
  private final ThreadLocal<SectionGatherer> gatherers;

  /** Minecraft's own sources for how blocks look. */
  public record Looks(
      BlockStateTable table,
      BlockColors colors,
      FluidStateModelSet fluids,
      boolean ambientOcclusion) {}

  /** One for each way the world can look; kept until the settings change. */
  public ThoriumMesher(Looks looks, SpriteRegistry sprites) {
    this.sprites = sprites;
    this.gatherers =
        ThreadLocal.withInitial(
            () -> new SectionGatherer(looks, new ModelEncoder(sprites, looks.ambientOcclusion)));
  }

  /** The textures met so far. */
  public SpriteRegistry sprites() {
    return this.sprites;
  }

  /** Does a job: builds the section's mesh, or reuses an old one if nothing has changed. */
  public void build(int job, SectionSnapshot snapshot) {
    Builds.begin();
    SectionGatherer gatherer = this.gatherers.get();
    snapshot.expand();
    final boolean anythingToDraw = gatherer.read(snapshot);
    Builds.Need need = Builds.reuse(job, gatherer.scan.ids, gatherer.light);
    if (need == Builds.Need.NOTHING) {
      return;
    }
    int[] free = gatherer.scan.freeRows();
    if (anythingToDraw) {
      Builds.run(job, free, gatherer.gather(leaves(need == Builds.Need.SIMPLE_MESH)));
    } else {
      Builds.empty(job, free);
    }
  }

  private static int leaves(boolean simple) {
    if (simple) {
      return OUTER_LEAVES_ONLY;
    }
    return ThoriumConfig.get().smartLeaves ? SMART_LEAVES : ALL_LEAVES;
  }
}
