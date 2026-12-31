package dev.thorium.cull;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.gpu.Gpu;
import dev.thorium.nativebridge.NativeCore;
import dev.thorium.render.ProjectionCapture;
import dev.thorium.render.TerrainTuner;
import dev.thorium.world.ThoriumSection;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;

public final class HiZ {
   public static final HiZ INSTANCE = new HiZ();
   private static final int SLOTS = 3;
   private static final double MAX_CAMERA_DRIFT = 4.0;
   private static final double NEAR_DISTANCE = 3.0;
   private final DepthPyramid pyramid = new DepthPyramid();
   private boolean failed;
   private final Matrix4f[] matrices = new Matrix4f[3];
   private final double[][] origins = new double[3][3];
   private final float[] readback = new float[1048576];
   private final int[] readInfo = new int[3];
   private final double[] box = new double[6];
   private final double[] params = new double[7];
   private final byte[] boxOut = new byte[1];
   private final Matrix4f frameViewProjection = new Matrix4f();
   private double frameX;
   private double frameY;
   private double frameZ;
   private boolean frameValid;
   /** With the camera at rest the depth picture stays the same, so only every few frames is it taken again (for block changes). */
   private static final int REST_FRAMES = 4;
   private final Matrix4f capturedViewProjection = new Matrix4f();
   private double capturedX = Double.NaN;
   private double capturedY;
   private double capturedZ;
   private int captures;
   private int rested;
   public static final int OCCLUDED = 128;

   private HiZ() {
      for (int i = 0; i < 3; i++) {
         this.matrices[i] = new Matrix4f();
      }
   }

   private static boolean enabled() {
      ThoriumConfig config = ThoriumConfig.get();
      return (config.sectionOcclusion || config.entityOcclusion) && config.occlusionPays;
   }

   public void beginFrame(CameraRenderState camera) {
      ProjectionCapture.viewProjection(camera, this.frameViewProjection);
      this.frameX = camera.pos.x;
      this.frameY = camera.pos.y;
      this.frameZ = camera.pos.z;
      this.frameValid = true;
      if (this.pyramid.isValid()) {
         double dx = this.frameX - this.pyramid.originX();
         double dy = this.frameY - this.pyramid.originY();
         double dz = this.frameZ - this.pyramid.originZ();
         if (dx * dx + dy * dy + dz * dz > 16.0) {
            this.pyramid.invalidate();
         }
      }

      if (enabled() && !this.usesRaster()) {
         this.poll();
      }
   }

   public boolean hasData() {
      return this.pyramid.isValid() && enabled();
   }

   public boolean isOccluded(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
      if (!this.pyramid.isValid()) {
         return false;
      } else {
         NativeCore core = NativeCore.get();
         if (core != null) {
            double[] box = this.box;
            box[0] = minX;
            box[1] = minY;
            box[2] = minZ;
            box[3] = maxX;
            box[4] = maxY;
            box[5] = maxZ;
            this.pyramid.fillParams(this.params, this.frameX, this.frameY, this.frameZ, 3.0);
            return core.cullBoxes(this.pyramid, this.params, box, 1, this.boxOut) > 0;
         } else {
            return this.isOccludedJava(minX, minY, minZ, maxX, maxY, maxZ);
         }
      }
   }

   boolean isOccludedJava(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
      if (!this.pyramid.isValid()) {
         return false;
      } else {
         double cx = Math.clamp(this.frameX, minX, maxX) - this.frameX;
         double cy = Math.clamp(this.frameY, minY, maxY) - this.frameY;
         double cz = Math.clamp(this.frameZ, minZ, maxZ) - this.frameZ;
         return cx * cx + cy * cy + cz * cz < 9.0 ? false : this.pyramid.isOccluded(minX, minY, minZ, maxX, maxY, maxZ);
      }
   }

   public int cullSections(
      int[] sections,
      float[] allBoxes,
      byte[] groupBoxes,
      float[] frustum,
      int count,
      long[] out,
      double cameraX,
      double cameraY,
      double cameraZ,
      boolean occlusion
   ) {
      boolean test = occlusion && this.pyramid.isValid();
      NativeCore core = NativeCore.get();
      if (core == null) {
         Arrays.fill(out, 0, count, 281474976710655L);
         return 0;
      } else {
         this.pyramid.fillParams(this.params, cameraX, cameraY, cameraZ, 3.0);
         return core.cullSectionsTight(test ? this.pyramid : null, this.params, sections, allBoxes, groupBoxes, frustum, count, out);
      }
   }

   public static int faceMask(double minX, double minY, double minZ, double cameraX, double cameraY, double cameraZ) {
      double x = cameraX - minX;
      double y = cameraY - minY;
      double z = cameraZ - minZ;
      int mask = 0;
      if (y < 15.0) {
         mask |= 1;
      }

      if (y > 1.0) {
         mask |= 2;
      }

      if (z < 15.0) {
         mask |= 4;
      }

      if (z > 1.0) {
         mask |= 8;
      }

      if (x < 15.0) {
         mask |= 16;
      }

      if (x > 1.0) {
         mask |= 32;
      }

      return mask;
   }

   public void reset() {
      this.pyramid.invalidate();
      this.capturedX = Double.NaN;
      Gpu gpu = Gpu.get();
      if (gpu != null) {
         gpu.hizReset();
      }
   }

   public void capture(RenderTarget target) {
      int depth = dev.thorium.gpu.GlIds.texture(target.getDepthTexture());
      if (!this.failed && this.frameValid && enabled() && !this.usesRaster() && depth > 0) {
         Gpu gpu = Gpu.get();
         if (gpu != null) {
            this.frameValid = false;
            if (this.resting()) {
               return;
            }

            int slot = gpu.hizCapture(depth, target.width, target.height);
            if (slot < 0) {
               Thorium.LOGGER.error("Occlusion capture failed, occlusion culling disabled: {}", gpu.lastError());
               this.failed = true;
               this.pyramid.invalidate();
            } else {
               this.matrices[slot].set(this.frameViewProjection);
               this.origins[slot][0] = this.frameX;
               this.origins[slot][1] = this.frameY;
               this.origins[slot][2] = this.frameZ;
            }
         }
      }
   }

   private static final int RASTER_WIDTH = 256;
   private static final int RASTER_HEIGHT = 144;
   private static final int RASTER_FACES = 16384;
   private final float[] rasterDepth = new float[RASTER_WIDTH * RASTER_HEIGHT];
   private final int[] rasterFaces = new int[RASTER_FACES];
   private int[] rasterStarts = new int[256];
   private final float[] rasterMatrix = new float[16];
   private final double[] rasterCamera = new double[3];

   public boolean usesRaster() {
      return ThoriumConfig.get().rasterOcclusion && NativeCore.get() != null;
   }

   /** Draws the nearest solid faces of this frame's view, nearest sections first, and makes them the depth picture. */
   public void raster(List<ThoriumSection> visible, int[] coords) {
      if (!enabled() || !this.usesRaster() || this.resting()) {
         return;
      }

      if (this.rasterStarts.length <= visible.size()) {
         this.rasterStarts = new int[visible.size() * 2];
      }

      int faces = 0;
      int count = 0;
      while (count < visible.size()) {
         int[] f = visible.get(count).occluders;
         if (faces + f.length > RASTER_FACES) {
            break;
         }

         this.rasterStarts[count++] = faces;
         System.arraycopy(f, 0, this.rasterFaces, faces, f.length);
         faces += f.length;
      }

      this.rasterStarts[count] = faces;
      this.rasterCamera[0] = this.frameX;
      this.rasterCamera[1] = this.frameY;
      this.rasterCamera[2] = this.frameZ;
      boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
      NativeCore.get()
         .raster(this.rasterDepth, RASTER_WIDTH, RASTER_HEIGHT, this.frameViewProjection.get(this.rasterMatrix), this.rasterCamera, zeroToOne, coords, this.rasterStarts, count, this.rasterFaces);
      this.pyramid.update(this.rasterDepth, RASTER_WIDTH, RASTER_HEIGHT, this.frameViewProjection, this.frameX, this.frameY, this.frameZ, zeroToOne);
   }

   private boolean resting() {
      if (!this.pyramid.isValid() || TerrainTuner.INSTANCE.running()) {
         return false; // the tuner stands still but must see what moving costs
      }

      boolean still = this.frameX == this.capturedX
         && this.frameY == this.capturedY
         && this.frameZ == this.capturedZ
         && this.frameViewProjection.equals(this.capturedViewProjection);
      if (!still) {
         this.capturedViewProjection.set(this.frameViewProjection);
         this.capturedX = this.frameX;
         this.capturedY = this.frameY;
         this.capturedZ = this.frameZ;
         this.captures = 0;
      }

      // The first few at a new spot are all taken, so the culling settles at once.
      if (++this.captures <= REST_FRAMES || ++this.rested >= REST_FRAMES) {
         this.rested = 0;
         return false;
      }

      return true;
   }

   private void poll() {
      Gpu gpu = Gpu.get();
      if (gpu != null) {
         while (gpu.hizPoll(this.readback, this.readInfo)) {
            int slot = this.readInfo[0];
            double[] origin = this.origins[slot];
            this.pyramid
               .update(
                  this.readback,
                  this.readInfo[1],
                  this.readInfo[2],
                  this.matrices[slot],
                  origin[0],
                  origin[1],
                  origin[2],
                  RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()
               );
         }
      }
   }
}
