package dev.thorium.cull;

import dev.thorium.config.ThoriumConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Leaves out mobs, block entities and particles that are hidden, far off or tiny. */
public final class Culling {
  /** Particles nearer than this cost more to test than to draw. */
  private static final double NEAR_PARTICLES_SQR = 256.0;

  private static final double ENTITY_MARGIN = 1.0;
  private static final double PARTICLE_RADIUS = 0.5;
  private static Counts last = new Counts();
  private static Counts counting = new Counts();

  private Culling() {}

  private static final class Counts {
    private int entities;
    private int blockEntities;
    private int particles;
    private int sides;
  }

  /** The counts below are for the frame that ends here. */
  public static void endFrame() {
    last = counting;
    counting = new Counts();
  }

  /** How many creatures and things were left out. */
  public static int entitiesCulled() {
    return last.entities;
  }

  /** How many chests, signs and the like were left out. */
  public static int blockEntitiesCulled() {
    return last.blockEntities;
  }

  /** How many particles were left out. */
  public static int particlesCulled() {
    return last.particles;
  }

  /** How many sides of mobs, chests and the like were left out. */
  public static int sidesCulled() {
    return last.sides;
  }

  /** This many more sides were left out. */
  public static void countSides(int sides) {
    counting.sides += sides;
  }

  static double projectedPixels(double radius, double distance, int height, double fovDegrees) {
    return distance <= radius
        ? Double.MAX_VALUE
        : radius / distance * height / Math.tan(Math.toRadians(fovDegrees) * 0.5);
  }

  private static Vec3 camera() {
    return Minecraft.getInstance().gameRenderer.mainCamera().position();
  }

  private static boolean isTiny(AABB box) {
    int threshold = ThoriumConfig.get().entityLodPixels;
    if (threshold <= 0) {
      return false;
    }
    Minecraft minecraft = Minecraft.getInstance();
    double radius = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) * 0.5;
    double distance = camera().distanceTo(box.getCenter());
    return projectedPixels(
            radius, distance, minecraft.getWindow().getHeight(), minecraft.options.fov().get())
        < threshold;
  }

  private static boolean isHidden(AABB box) {
    return ThoriumConfig.get().entityOcclusion
        && HiZ.INSTANCE.hasData()
        && HiZ.INSTANCE.isOccluded(box);
  }

  /** Whether a creature or thing can be left out of the picture. */
  public static boolean isEntityHidden(Entity entity) {
    if (alwaysShown(entity)) {
      return false;
    }
    AABB box = entity.getBoundingBox();
    boolean hidden = isTiny(box) || isHidden(box.inflate(ENTITY_MARGIN));
    if (hidden) {
      counting.entities++;
    }
    return hidden;
  }

  private static boolean alwaysShown(Entity entity) {
    LocalPlayer player = Minecraft.getInstance().player;
    return entity instanceof Player
        || entity.isCurrentlyGlowing()
        || entity.equals(Minecraft.getInstance().getCameraEntity())
        || (entity instanceof Leashable leashable && leashable.isLeashed())
        || (player != null
            && (entity.hasIndirectPassenger(player) || player.hasIndirectPassenger(entity)));
  }

  /** Whether a chest, sign or the like can be left out of the picture. */
  public static boolean isBlockEntityHidden(BlockEntity blockEntity) {
    BlockPos pos = blockEntity.getBlockPos();
    AABB block = new AABB(pos);
    // One more block above: beacons, banners and chests reach out of their own.
    boolean hidden =
        isBeyond(ThoriumConfig.get().blockEntityDistance, Vec3.atCenterOf(pos))
            || isTiny(block)
            || isHidden(block.inflate(ENTITY_MARGIN).expandTowards(0.0, 1.0, 0.0));
    if (hidden) {
      counting.blockEntities++;
    }
    return hidden;
  }

  private static boolean isBeyond(int distance, Vec3 position) {
    return distance > 0 && camera().distanceToSqr(position) > (double) distance * distance;
  }

  /** Whether a particle can be left out of the picture. */
  public static boolean isParticleHidden(double x, double y, double z) {
    Vec3 position = new Vec3(x, y, z);
    boolean hidden =
        isBeyond(ThoriumConfig.get().particleDistance, position)
            || (camera().distanceToSqr(position) > NEAR_PARTICLES_SQR
                && isHidden(new AABB(position, position).inflate(PARTICLE_RADIUS)));
    if (hidden) {
      counting.particles++;
    }
    return hidden;
  }
}
