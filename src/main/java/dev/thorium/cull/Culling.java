package dev.thorium.cull;

import dev.thorium.config.ThoriumConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class Culling {
   private static final double PARTICLE_OCCLUSION_MIN_DISTANCE_SQR = 256.0;
   public static int statEntitiesCulled;
   public static int statBlockEntitiesCulled;
   public static int statParticlesCulled;
   private static int countedEntities;
   private static int countedBlockEntities;
   private static int countedParticles;

   private Culling() {
   }

   public static void endFrame() {
      statEntitiesCulled = countedEntities;
      statBlockEntitiesCulled = countedBlockEntities;
      statParticlesCulled = countedParticles;
      countedEntities = 0;
      countedBlockEntities = 0;
      countedParticles = 0;
   }

   static double projectedPixels(double radius, double distance, int screenHeight, double fovDegrees) {
      return distance <= radius ? Double.MAX_VALUE : radius / distance * screenHeight / Math.tan(Math.toRadians(fovDegrees) * 0.5);
   }

   private static boolean isTiny(AABB box, Minecraft minecraft) {
      int threshold = ThoriumConfig.get().entityLodPixels;
      if (threshold <= 0) {
         return false;
      } else {
         Vec3 camera = minecraft.gameRenderer.mainCamera().position();
         double radius = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) * 0.5;
         double distance = Math.sqrt(camera.distanceToSqr(box.getCenter()));
         return projectedPixels(radius, distance, minecraft.getWindow().getHeight(), ((Integer)minecraft.options.fov().get()).intValue()) < threshold;
      }
   }

   public static boolean isEntityHidden(Entity entity) {
      Minecraft minecraft = Minecraft.getInstance();
      boolean occlusion = ThoriumConfig.get().entityOcclusion && HiZ.INSTANCE.hasData();
      if (!occlusion && ThoriumConfig.get().entityLodPixels <= 0) {
         return false;
      } else if (!(entity instanceof Player)
         && !entity.isCurrentlyGlowing()
         && entity != minecraft.getCameraEntity()
         && (minecraft.player == null || !entity.hasIndirectPassenger(minecraft.player) && !minecraft.player.hasIndirectPassenger(entity))) {
         if (entity instanceof Leashable leashable && leashable.isLeashed()) {
            return false;
         } else {
            AABB box = entity.getBoundingBox();
            if (isTiny(box, minecraft)) {
               countedEntities++;
               return true;
            } else if (occlusion && HiZ.INSTANCE.isOccluded(box.minX - 1.0, box.minY - 1.0, box.minZ - 1.0, box.maxX + 1.0, box.maxY + 1.0, box.maxZ + 1.0)) {
               countedEntities++;
               return true;
            } else {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static boolean isBlockEntityHidden(BlockEntity blockEntity) {
      ThoriumConfig config = ThoriumConfig.get();
      BlockPos pos = blockEntity.getBlockPos();
      if (config.blockEntityDistance > 0) {
         Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
         double maxDistance = config.blockEntityDistance;
         if (camera.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > maxDistance * maxDistance) {
            countedBlockEntities++;
            return true;
         }
      }

      if (isTiny(new AABB(pos), Minecraft.getInstance())) {
         countedBlockEntities++;
         return true;
      } else if (config.entityOcclusion
         && HiZ.INSTANCE.hasData()
         && HiZ.INSTANCE.isOccluded(pos.getX() - 1, pos.getY() - 1, pos.getZ() - 1, pos.getX() + 2, pos.getY() + 3, pos.getZ() + 2)) {
         countedBlockEntities++;
         return true;
      } else {
         return false;
      }
   }

   public static boolean isParticleHidden(double x, double y, double z) {
      ThoriumConfig config = ThoriumConfig.get();
      Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
      double distanceSqr = camera.distanceToSqr(x, y, z);
      if (config.particleDistance > 0 && distanceSqr > (double)config.particleDistance * config.particleDistance) {
         countedParticles++;
         return true;
      } else if (config.entityOcclusion
         && distanceSqr > 256.0
         && HiZ.INSTANCE.hasData()
         && HiZ.INSTANCE.isOccluded(x - 0.5, y - 0.5, z - 0.5, x + 0.5, y + 0.5, z + 0.5)) {
         countedParticles++;
         return true;
      } else {
         return false;
      }
   }
}
