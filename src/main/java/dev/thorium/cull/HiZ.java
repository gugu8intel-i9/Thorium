package dev.thorium.cull;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.gpu.GlIds;
import dev.thorium.gpu.Gpu;
import dev.thorium.nativebridge.NativeCore;
import dev.thorium.nativebridge.NativeCulling;
import dev.thorium.render.ProjectionCapture;
import dev.thorium.render.TerrainTuner;
import dev.thorium.world.ThoriumSection;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/** Finds what is hidden behind terrain, from how deep the last frames' views were. */
public final class HiZ {
  public static final HiZ INSTANCE = new HiZ();

  /** Things nearer than this are never counted as hidden. */
  static final double NEAR = 3.0;

  private static final int SLOTS = 3;
  private static final int MOST_PIXELS = 1 << 20;
  private static final double MOST_CAMERA_DRIFT = 4.0;

  /**
   * With the camera at rest the depth picture stays the same, so only every few frames is it taken
   * again (for block changes).
   */
  private static final int REST_FRAMES = 4;

  private final DepthPyramid pyramid = new DepthPyramid();
  private final FaceRaster raster = new FaceRaster();
  private final DepthPicture.View[] captured = new DepthPicture.View[SLOTS];
  private final float[] readback = new float[MOST_PIXELS];
  private final int[] readInfo = new int[SLOTS];
  private final byte[] hidden = new byte[1];
  private final Matrix4f viewProjection = new Matrix4f();
  private final Matrix4f lastViewProjection = new Matrix4f();
  private Vec3 camera = Vec3.ZERO;
  private @Nullable Vec3 lastCamera;
  private boolean frameStarted;
  private boolean failed;
  private int captures;
  private int rested;

  private HiZ() {}

  private static boolean enabled() {
    ThoriumConfig config = ThoriumConfig.get();
    return (config.sectionOcclusion || config.entityOcclusion) && config.occlusionPays;
  }

  private static boolean usesRaster() {
    return ThoriumConfig.get().rasterOcclusion && NativeCore.get() != null;
  }

  private DepthPicture.View view() {
    return new DepthPicture.View(
        new Matrix4f(this.viewProjection),
        this.camera,
        RenderSystem.getDevice().getDeviceInfo().isZZeroToOne());
  }

  /** Takes this frame's view, and any picture that is ready. */
  public void beginFrame(CameraRenderState state) {
    ProjectionCapture.viewProjection(state, this.viewProjection);
    this.camera = state.pos;
    this.frameStarted = true;
    if (this.camera.distanceToSqr(this.pyramid.origin()) > MOST_CAMERA_DRIFT * MOST_CAMERA_DRIFT) {
      this.pyramid.invalidate();
    }
    if (enabled() && !usesRaster()) {
      this.takeFinished();
    }
  }

  private void takeFinished() {
    Gpu gpu = Gpu.get();
    while (gpu != null && gpu.hizPoll(this.readback, this.readInfo)) {
      this.pyramid.update(
          new DepthPicture(
              this.readback, this.readInfo[1], this.readInfo[2], this.captured[this.readInfo[0]]));
    }
  }

  boolean hasData() {
    return this.pyramid.isValid() && enabled();
  }

  static double[] corners(AABB box) {
    return new double[] {box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ};
  }

  boolean isOccluded(AABB box) {
    if (!this.pyramid.isValid()) {
      return false;
    }
    NativeCore core = NativeCore.get();
    if (core == null) {
      return occludedJava(this.pyramid, this.camera, box);
    }
    double[] params = this.pyramid.params(this.camera, NEAR);
    return core.culling().cullBoxes(this.pyramid, params, corners(box), this.hidden) > 0;
  }

  static boolean occludedJava(DepthPyramid pyramid, Vec3 camera, AABB box) {
    return box.distanceToSqr(camera) >= NEAR * NEAR && pyramid.isOccluded(box);
  }

  /** Fills {@code masks} with what shows of each section. */
  public void cullSections(SectionBoxes boxes, float[] frustum, boolean occlusion, long[] masks) {
    NativeCore core = NativeCore.get();
    if (core == null) {
      Arrays.fill(masks, 0, boxes.count(), ThoriumSection.ALL_GROUPS);
      return;
    }
    core.culling()
        .cullSections(
            occlusion && this.hasData() ? this.pyramid.levels() : DepthPyramid.Levels.NONE,
            this.pyramid.params(this.camera, NEAR),
            boxes,
            new NativeCulling.Frustum(frustum, masks));
  }

  /** Starts over, for a new world. */
  public void reset() {
    this.pyramid.invalidate();
    this.lastCamera = null;
    Gpu gpu = Gpu.get();
    if (gpu != null) {
      gpu.hizReset();
    }
  }

  /** Has the graphics card copy a small version of this frame's depths back. */
  public void capture(RenderTarget target) {
    Gpu gpu = Gpu.get();
    int depth = GlIds.texture(target.getDepthTexture());
    if (gpu == null || depth <= 0 || this.failed || !enabled() || usesRaster()) {
      return;
    }
    if (!this.frameStarted) {
      return;
    }
    this.frameStarted = false;
    if (this.resting()) {
      return;
    }
    int slot = gpu.hizCapture(depth, target.width, target.height);
    if (slot < 0) {
      String cause = gpu.lastError();
      Thorium.LOGGER.error("Occlusion capture failed, occlusion culling disabled: {}", cause);
      this.failed = true;
      this.pyramid.invalidate();
      return;
    }
    this.captured[slot] = this.view();
  }

  /**
   * Draws the nearest solid faces of this frame's view, nearest sections first, and makes them the
   * depth picture.
   */
  public void raster(List<ThoriumSection> visible, int[] positions) {
    NativeCore core = NativeCore.get();
    if (core != null && enabled() && usesRaster() && !this.resting()) {
      this.pyramid.update(this.raster.draw(core.culling(), visible, positions, this.view()));
    }
  }

  private boolean resting() {
    if (!this.pyramid.isValid() || TerrainTuner.INSTANCE.running()) {
      return false; // the tuner stands still but must see what moving costs
    }
    if (!this.camera.equals(this.lastCamera)
        || !this.viewProjection.equals(this.lastViewProjection)) {
      this.lastViewProjection.set(this.viewProjection);
      this.lastCamera = this.camera;
      this.captures = 0;
    }
    // The first few at a new spot are all taken, so the culling settles at once.
    this.captures++;
    if (this.captures > REST_FRAMES) {
      this.rested++;
      if (this.rested < REST_FRAMES) {
        return true;
      }
    }
    this.rested = 0;
    return false;
  }
}
