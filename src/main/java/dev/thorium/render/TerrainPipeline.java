package dev.thorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.gpu.Gpu;
import dev.thorium.misc.FramePart;
import dev.thorium.misc.GpuProfiler;
import dev.thorium.misc.PartCosts;
import dev.thorium.nativebridge.Land;
import dev.thorium.nativebridge.LandFrame;
import dev.thorium.nativebridge.LandStats;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** How the terrain is drawn on this computer; the Rust core does the drawing. */
public final class TerrainPipeline {
  private final DrawTier tier = DrawTier.choose();
  private final Land land;
  private final FrameBlock block = new FrameBlock();

  private final Matrix4f view = new Matrix4f();
  private final Matrix4f projection = new Matrix4f();
  private LandFrame.FogEnds fogEnds = LandFrame.FogEnds.NONE;
  private int waterMask;
  private boolean prepared;
  private boolean failureLogged;

  /** Picks the best way of drawing this graphics card can do. */
  public TerrainPipeline() {
    this.land =
        new Land(
            this.tier == DrawTier.C,
            VideoMemory.budget(),
            Minecraft.getInstance().options.getEffectiveRenderDistance());
    String how = this.tier.description();
    Thorium.LOGGER.info("Thorium terrain draw tier {} ({})", this.tier, how);
  }

  /** The way of drawing in use. */
  public DrawTier tier() {
    return this.tier;
  }

  /** What is drawn. */
  public Land land() {
    return this.land;
  }

  /** What the last frame drew. */
  public LandStats stats() {
    return this.land.stats();
  }

  /** How far away the fog hides everything. */
  public void setFogEnds(LandFrame.FogEnds ends) {
    this.fogEnds = ends;
  }

  /** GL name of the depths water must stay behind (inside boats), or 0 without any. */
  public void setWaterMask(int texture) {
    this.waterMask = texture;
  }

  /** What a frame doesn't draw. */
  public LandFrame.Style leftOut() {
    ThoriumConfig config = ThoriumConfig.get();
    return new LandFrame.Style(config.faceCulling, config.detailDistance, this.fogEnds);
  }

  /** The frame's draws are known: from now on it can be drawn. */
  public void prepare(Matrix4fc rotation, Matrix4fc viewProjection) {
    this.view.set(rotation);
    this.projection.set(viewProjection).mul(new Matrix4f(rotation).invert());
    this.prepared = true;
  }

  /** Called when the frame is done. */
  public void endFrame() {
    this.prepared = false;
  }

  /** Draws the solid terrain, or the water and glass. */
  public void render(DrawTarget target, boolean translucent) {
    GpuBufferSlice fog = RenderSystem.getShaderFog();
    GpuBufferSlice projectionBuffer = RenderSystem.getProjectionMatrixBuffer();
    if (!this.prepared
        || target.color() <= 0
        || target.depth() <= 0
        || fog == null
        || projectionBuffer == null
        || PartCosts.skips(translucent ? PartCosts.Part.WATER : PartCosts.Part.LAND)) {
      return;
    }
    // One matrix for everything: Minecraft's projection as it wrote it this frame, walking sway
    // included, or the camera's when that copy is missing.
    Matrix4f written = ProjectionCapture.get(projectionBuffer.buffer());
    this.block.view(new Matrix4f(written != null ? written : this.projection).mul(this.view));
    this.block.target(target, fog, projectionBuffer);
    this.block.textures();
    this.block.pass(translucent, this.waterMask);
    this.block.keeping(!translucent && mayKeep());
    GpuProfiler.SECTIONS.begin(translucent ? FramePart.WATER : FramePart.TERRAIN);
    this.draw();
    GpuProfiler.SECTIONS.end();
  }

  /** Whether the land may be shown from a picture while nothing moves: not while timing parts. */
  private static boolean mayKeep() {
    return ThoriumConfig.get().keepStillLand && !PartCosts.INSTANCE.running();
  }

  private void draw() {
    boolean drawn = Land.draw(this.block.ints(), this.block.floats());
    if (!drawn && !this.failureLogged) {
      this.failureLogged = true;
      String cause = Gpu.require().lastError();
      Thorium.LOGGER.error("Couldn't draw the terrain: {}", cause);
    }
  }
}
