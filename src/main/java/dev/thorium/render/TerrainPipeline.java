package dev.thorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.gpu.Gpu;
import dev.thorium.gpu.TerrainDrawing;
import dev.thorium.mesh.GreedyMerger;
import dev.thorium.misc.FramePart;
import dev.thorium.misc.GpuProfiler;
import dev.thorium.misc.PartCosts;
import dev.thorium.world.ThoriumSection;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.LongStream;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** Draws the terrain: lists the draws of each frame and hands them to the Rust core. */
public final class TerrainPipeline {
  private static final int FIRST_SECTIONS = 4096;
  private static final int FIRST_SEGMENTS = 256;
  private static final int MATRIX_FLOATS = 16;
  private final TerrainDrawing drawing = new TerrainDrawing();
  private final DrawTier tier;
  private final TerrainStorage storage;
  private final DrawPlanner planner = new DrawPlanner();
  private final FrameBlock block = new FrameBlock();
  private final KeptLand kept = new KeptLand();

  /** Mesa's llvmpipe and the like: the drawing runs on the processor. */
  private final boolean softwareRenderer;

  private final Matrix4f view = new Matrix4f();
  private final Matrix4f projection = new Matrix4f();
  private final Matrix4f combined = new Matrix4f();
  private final float[] matrix = new float[MATRIX_FLOATS];
  private int[] candidates = new int[FIRST_SECTIONS];
  private MemorySegment segments = TerrainDrawing.ints(FIRST_SEGMENTS);
  private TerrainVariant variant = TerrainVariant.DEFAULT;
  private Vec3 camera = Vec3.ZERO;
  private DrawStats stats = DrawStats.NONE;
  private int waterMask;
  private boolean listedByGpu;
  private boolean prepared;
  private long drawNanos;

  /** What the last frame drew, and what it left out. */
  public static final class DrawStats {
    private static final DrawStats NONE = new DrawStats(0, 0, new long[Kind.COUNT], new Left(0, 0));
    private final int draws;
    private final int ranges;
    private final long[] quads;
    private final Left left;

    /** Groups facing away, and see-through sections not on the graphics card. */
    public record Left(int groupsSkipped, int translucentMissing) {}

    private DrawStats(int draws, int ranges, long[] quads, Left left) {
      this.draws = draws;
      this.ranges = ranges;
      this.quads = quads;
      this.left = left;
    }

    /** How many draws the last frame took. */
    public int draws() {
      return this.draws;
    }

    /** How many runs of faces they covered. */
    public int ranges() {
      return this.ranges;
    }

    /** By {@link Kind}. */
    public LongStream quads() {
      return Arrays.stream(this.quads);
    }

    /** The faces that weren't drawn, and why. */
    public Left left() {
      return this.left;
    }

    /** How many solid faces were drawn. */
    public long opaqueQuads() {
      long total = 0L;
      for (int kind = 0; kind < Kind.TRANSLUCENT; kind++) {
        total += this.quads[kind];
      }
      return total;
    }
  }

  /** Picks the best way of drawing this graphics card can do. */
  public TerrainPipeline() {
    Gpu gpu = Gpu.require();
    String renderer = gpu.renderer().toLowerCase(Locale.ROOT);
    this.softwareRenderer =
        renderer.contains("llvmpipe")
            || renderer.contains("softpipe")
            || renderer.contains("software");
    DrawTier best = DrawTier.choose();
    if (best == DrawTier.A && !this.drawing.startCulling()) {
      String cause = gpu.lastError();
      Thorium.LOGGER.error("GPU culling unavailable, culling on the CPU: {}", cause);
      best = DrawTier.withoutCompute();
    }
    this.tier = best;
    this.storage = new TerrainStorage(best == DrawTier.C);
    GreedyMerger.setMergeFaces(this.variant.mergesFaces());
    String how = best.description();
    Thorium.LOGGER.info("Thorium terrain draw tier {} ({})", best, how);
  }

  /** The way of drawing in use. */
  public DrawTier tier() {
    return this.tier;
  }

  /** Where the meshes are. */
  public TerrainStorage storage() {
    return this.storage;
  }

  /** The finer choices within that way of drawing. */
  public TerrainVariant variant() {
    return this.variant;
  }

  /** What the last frame drew. */
  public DrawStats stats() {
    return this.stats;
  }

  /** Returns whether every section has to be built again for it. */
  boolean setVariant(TerrainVariant newVariant) {
    this.variant = newVariant;
    boolean merge = newVariant.mergesFaces();
    if (merge == GreedyMerger.mergeFaces()) {
      return false;
    }
    GreedyMerger.setMergeFaces(merge);
    return true;
  }

  /** Whether the graphics card itself works out what shows. */
  public boolean gpuCullingActive() {
    return this.tier == DrawTier.A && ThoriumConfig.get().gpuCulling;
  }

  /** How far away the fog hides everything: the edge of the world, and weather or water. */
  public void setFogEnds(float edge, float environment) {
    this.planner.setFogEnds(edge, environment);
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

  /** Lists the draws of a frame for the sections in view. */
  public void prepare(
      List<ThoriumSection> visible, Vec3 position, Matrix4fc rotation, Matrix4f viewProjection) {
    this.camera = position;
    this.view.set(rotation);
    this.projection.set(viewProjection).mul(new Matrix4f(rotation).invert());
    this.listedByGpu = this.gpuCullingActive();
    if (this.listedByGpu) {
      this.sendCandidates(visible, viewProjection);
    }
    this.planner.plan(visible, position, this.style(), this.listedByGpu);
    DrawCommands commands = this.planner.commands;
    this.stats =
        new DrawStats(
            commands.size(),
            commands.totalRanges(),
            commands.quads(),
            new DrawStats.Left(this.planner.groupsSkipped(), this.planner.translucentMissing()));
    if (this.tier != DrawTier.C) {
      this.drawing.uploadCommands(commands.address(), commands.ints());
    }
    this.prepared = true;
  }

  /**
   * Tier C draws each kind with one index list made from the ranges, so joining them only adds
   * hidden quads, and apart they keep their order from near to far.
   */
  private DrawPlanner.Style style() {
    int gap = this.variant.mergeGap();
    if (this.tier == DrawTier.C) {
      gap = -1;
    } else if (this.variant.flatFor(this.tier)) {
      gap = 0;
    }
    return new DrawPlanner.Style(gap, this.tier == DrawTier.C, this.variant.regions());
  }

  private void sendCandidates(List<ThoriumSection> visible, Matrix4f viewProjection) {
    if (this.candidates.length < visible.size()) {
      this.candidates = new int[visible.size() * 2];
    }
    int count = 0;
    for (ThoriumSection section : visible) {
      if (section.hasGeometry()) {
        this.candidates[count] = section.slot;
        count++;
      }
    }
    viewProjection.get(this.matrix);
    double[] position = {this.camera.x, this.camera.y, this.camera.z};
    this.drawing.prepareCulling(
        new TerrainDrawing.Candidates(this.candidates, count, this.storage.slotCapacity()),
        this.matrix,
        position);
  }

  /** Called when the frame is done. */
  public void endFrame() {
    this.prepared = false;
  }

  /** Draws the solid terrain, or the water and glass. */
  public void render(DrawTarget target, boolean translucent) {
    if (!this.prepared
        || target.color() <= 0
        || target.depth() <= 0
        || PartCosts.skips(translucent ? PartCosts.Part.WATER : PartCosts.Part.LAND)) {
      return;
    }
    GpuBufferSlice fog = RenderSystem.getShaderFog();
    GpuBufferSlice projectionBuffer = RenderSystem.getProjectionMatrixBuffer();
    if (fog == null || projectionBuffer == null) {
      return;
    }
    // One matrix for everything: Minecraft's projection as it wrote it this frame, walking sway
    // included, or the camera's when that copy is missing.
    Matrix4f written = ProjectionCapture.get(projectionBuffer.buffer());
    this.combined.set(written != null ? written : this.projection).mul(this.view);
    boolean keeping = !translucent && this.standsStill();
    if (keeping && this.kept.show(this.scene(target), this.planner.commands)) {
      return;
    }
    GpuProfiler.SECTIONS.begin(translucent ? FramePart.WATER : FramePart.TERRAIN);
    boolean inPieces = this.tier == DrawTier.C && this.variant.piecesFor(this.softwareRenderer);
    GpuProfiler.SECTIONS.handOverEachPart(inPieces);
    this.block.target(target, fog, projectionBuffer);
    this.block.textures(this.storage.materials(), this.variant.sampling());
    this.block.style(this.tier, this.variant, inPieces);
    this.block.pass(translucent, this.waterMask);
    this.block.buffers(this.storage);
    this.block.commands(this.planner.commands, this.listedByGpu);
    this.block.camera(this.camera, this.combined);
    this.draw();
    GpuProfiler.SECTIONS.end();
    if (keeping) {
      this.kept.keep(target);
    }
  }

  /** Whether the land could look the same as in the frame before: nothing fades in or is tried. */
  private boolean standsStill() {
    double fadeSeconds = Minecraft.getInstance().options.chunkSectionFadeInTime().get();
    double fadeMs = fadeSeconds * Duration.ofSeconds(1).toMillis();
    return ThoriumConfig.get().keepStillLand
        && !this.listedByGpu
        && !PartCosts.INSTANCE.running()
        && !TerrainTuner.INSTANCE.running()
        && Util.getMillis() - this.storage.lastUpload() > fadeMs;
  }

  private KeptLand.Scene scene(DrawTarget target) {
    return new KeptLand.Scene(
        target,
        new Matrix4f(this.combined),
        this.camera,
        new KeptLand.Moment(SpriteAnimation.ticks(), this.storage.uploads(), this.variant));
  }

  private void draw() {
    DrawCommands commands = this.planner.commands;
    int count = commands.segmentCount();
    if (this.segments.byteSize() < (long) count * Integer.BYTES) {
      this.segments = TerrainDrawing.ints(count * 2);
    }
    MemorySegment.copy(commands.segmentEnds(), 0, this.segments, ValueLayout.JAVA_INT, 0L, count);
    long start = System.nanoTime();
    this.drawing.draw(
        this.block.ints(),
        this.block.floats(),
        this.segments,
        new TerrainDrawing.DrawList(commands.address(), commands.ints(), count));
    this.drawNanos += System.nanoTime() - start;
  }
}
