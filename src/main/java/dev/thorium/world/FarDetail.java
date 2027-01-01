package dev.thorium.world;

import dev.thorium.config.ThoriumConfig;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Decides which sections are far enough for the simpler mesh. */
final class FarDetail {
  private static final int STEP_BITS = 3;

  /** Blocks of slack, so that walking back and forth doesn't flicker. */
  private static final int SLACK = 8;

  private static final int HALF = 8;
  private BlockPos lastCell = BlockPos.ZERO;
  private int lastDistance = -1;

  /** Calls {@code rebuild} for the sections that crossed the distance. */
  void update(SectionMap sections, Vec3 camera, Consumer<ThoriumSection> rebuild) {
    BlockPos at = BlockPos.containing(camera);
    BlockPos cell =
        new BlockPos(at.getX() >> STEP_BITS, at.getY() >> STEP_BITS, at.getZ() >> STEP_BITS);
    int distance = ThoriumConfig.get().lodDistance;
    if (distance == this.lastDistance && cell.equals(this.lastCell)) {
      return;
    }
    this.lastCell = cell;
    this.lastDistance = distance;
    for (ThoriumSection section : sections.all()) {
      section.lodWanted = wanted(section, camera);
      if (!section.hasGeometry() && section.ramCopy == null) {
        section.lodBuilt = section.lodWanted; // nothing to draw: the same at any distance
      } else if (section.built && section.lodWanted != section.lodBuilt && !section.dirty) {
        rebuild.accept(section);
      }
    }
  }

  static boolean wanted(ThoriumSection section, Vec3 camera) {
    int distance = ThoriumConfig.get().lodDistance;
    if (distance <= 0) {
      return false;
    }
    double limit = distance;
    if (section.built) {
      limit += section.lodBuilt ? -SLACK : SLACK;
    }
    double away =
        Math.sqrt(
            camera.distanceToSqr(
                section.minBlockX() + HALF,
                section.minBlockY() + HALF,
                section.minBlockZ() + HALF));
    return away > limit;
  }
}
