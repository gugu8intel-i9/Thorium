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
import dev.thorium.nativebridge.NativeCore;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** How the terrain is drawn on this computer; the Rust core does the drawing. */
public final class TerrainPipeline {
  private final DrawTier tier = DrawTier.choose();
  private final Land land;
  private final FrameBlock block = new FrameBlock();

  /** Mesa's llvmpipe and the like: the drawing runs on the processor. */
  private final boolean softwareRenderer;

  private final Matrix4f view = new Matrix4f();
  private final Matrix4f projection = new Matrix4f();
  private TerrainVariant variant = TerrainVariant.DEFAULT;
  private LandFrame.FogEnds fogEnds = LandFrame.FogEnds.NONE;
  private int waterMask;
  private boolean prepared;
  private boolean failureLogged;
  private long drawNanos;

  /** Picks the best way of drawing this graphics card can do. */
  public TerrainPipeline() {
    String renderer = Gpu.require().renderer().toLowerCase(Locale.ROOT);
    this.softwareRenderer =
        renderer.contains("llvmpipe")
            || renderer.contains("softpipe")
            || renderer.contains("software");
    this.land =
        new Land(
            this.tier == DrawTier.C,
            VideoMemory.budget(),
            Minecraft.getInstance().options.getEffectiveRenderDistance());
    setMergeFaces(this.variant.mergesFaces());
    String how = this.tier.description();
    Thorium.LOGGER.info("Thorium terrain draw tier {} ({})", this.tier, how);
  }

  private static void setMergeFaces(boolean merge) {
    NativeCore core = NativeCore.get();
    if (core != null) {
      core.mergeFaces(merge);
    }
  }

  /** The way of drawing in use. */
  public DrawTier tier() {
    return this.tier;
  }

  /** What is drawn. */
  public Land land() {
    return this.land;
  }

  /** The finer choices within that way of drawing. */
  public TerrainVariant variant() {
    return this.variant;
  }

  /** What the last frame drew. */
  public LandStats stats() {
    return this.land.stats();
  }

  /** Returns whether every section has to be built again for it. */
  boolean setVariant(TerrainVariant newVariant) {
    boolean merge = newVariant.mergesFaces();
    boolean rebuild = merge != this.variant.mergesFaces();
    this.variant = newVariant;
    setMergeFaces(merge);
    return rebuild;
  }

  /** How far away the fog hides everything. */
  public void setFogEnds(LandFrame.FogEnds ends) {
    this.fogEnds = ends;
  }

  /** GL name of the depths water must stay behind (inside boats), or 0 without any. */
  public void setWaterMask(int texture) {
    this.waterMask = texture;
  }

  /** How long drawing has kept the processor since this was last asked. */
  long takeDrawNanos() {
    long nanos = this.drawNanos;
    this.drawNanos = 0L;
    return nanos;
  }

  /**
   * How the draws are put together. Tier C draws each kind with one index list made from the
   * ranges, so joining them only adds hidden quads, and apart they keep their order from near to
   * far.
   */
  public LandFrame.Style style() {
    int gap = this.variant.mergeGap();
    if (this.tier == DrawTier.C) {
      gap = -1;
    } else if (this.variant.flatFor(this.tier)) {
      gap = 0;
    }
    ThoriumConfig config = ThoriumConfig.get();
    return new LandFrame.Style(
        gap, this.variant.regions(), config.faceCulling, config.detailDistance, this.fogEnds);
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
    boolean inPieces = this.tier == DrawTier.C && this.variant.piecesFor(this.softwareRenderer);
    this.block.target(target, fog, projectionBuffer);
    this.block.textures(this.variant.sampling());
    this.block.pass(translucent, this.waterMask, inPieces);
    this.block.keeping(!translucent && mayKeep(), this.variant);
    GpuProfiler.SECTIONS.begin(translucent ? FramePart.WATER : FramePart.TERRAIN);
    GpuProfiler.SECTIONS.handOverEachPart(inPieces);
    this.draw();
    GpuProfiler.SECTIONS.end();
  }

  /** Whether the land may be shown from a picture while nothing moves: not while it is measured. */
  private static boolean mayKeep() {
    return ThoriumConfig.get().keepStillLand
        && !PartCosts.INSTANCE.running()
        && !TerrainTuner.INSTANCE.running();
  }

  private void draw() {
    long start = System.nanoTime();
    boolean drawn = Land.draw(this.block.ints(), this.block.floats());
    this.drawNanos += System.nanoTime() - start;
    if (!drawn && !this.failureLogged) {
      this.failureLogged = true;
      String cause = Gpu.require().lastError();
      Thorium.LOGGER.error("Couldn't draw the terrain: {}", cause);
    }
  }
}
