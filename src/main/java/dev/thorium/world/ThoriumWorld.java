package dev.thorium.world;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.thorium.Thorium;
import dev.thorium.compat.Shaders;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.cull.HiZ;
import dev.thorium.gpu.GlIds;
import dev.thorium.gpu.Gpu;
import dev.thorium.mesh.BlockStateTable;
import dev.thorium.mesh.SpriteRegistry;
import dev.thorium.mesh.ThoriumMesher;
import dev.thorium.nativebridge.Builds;
import dev.thorium.nativebridge.Land;
import dev.thorium.nativebridge.LandFrame;
import dev.thorium.render.DrawTarget;
import dev.thorium.render.ProjectionCapture;
import dev.thorium.render.SpriteAnimation;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.render.TerrainTuner;
import it.unimi.dsi.fastutil.longs.LongIterator;
import java.time.Duration;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ChunkLoadingRenderState;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/** Thorium's side of the world being played: its sections and what draws them. */
public final class ThoriumWorld {
  public static final ThoriumWorld INSTANCE = new ThoriumWorld();
  private static final Identifier USUAL = Identifier.withDefaultNamespace("block/stone");
  @Nullable private Boolean active;
  @Nullable private TerrainPipeline pipeline;
  @Nullable private SectionManager manager;
  private final Matrix4f viewProjection = new Matrix4f();

  private ThoriumWorld() {}

  /** Whether Thorium, not Minecraft, draws the terrain. */
  public boolean isActive() {
    if (this.active == null) {
      this.active = decide();
    }

    return this.active;
  }

  private static boolean decide() {
    if (Shaders.SODIUM) {
      Thorium.LOGGER.info(
          "Sodium is installed: it draws the terrain (shader packs work through Iris),"
              + " Thorium speeds up the rest");
      return false;
    }
    if (!ThoriumConfig.get().terrainRenderer) {
      Thorium.LOGGER.info("Thorium terrain disabled in config, using vanilla chunk rendering");
      return false;
    }
    String backend = RenderSystem.getDevice().getDeviceInfo().backendName();
    if (!"OpenGL".equals(backend)) {
      Thorium.LOGGER.warn(
          "Thorium terrain needs the OpenGL backend (running {}), using vanilla chunk rendering",
          backend);
      return false;
    }
    if (Gpu.get() == null) {
      return false;
    }
    Thorium.LOGGER.info(
        "Thorium terrain active: own chunk builder, greedy grid quads, vertex pulling");
    return true;
  }

  /** Empty outside a world. */
  public Optional<SectionManager> manager() {
    return Optional.ofNullable(this.manager);
  }

  /** Empty until the first world. */
  public Optional<TerrainPipeline> pipeline() {
    return Optional.ofNullable(this.pipeline);
  }

  /** Starts from nothing, for a new world or settings. */
  public void reset(ClientLevel level, Options options) {
    this.closeLevel();
    if (this.pipeline == null) {
      this.pipeline = new TerrainPipeline();
      TerrainTuner.INSTANCE.applySaved(this.pipeline);
    }
    LeavesBlock.setCutoutLeaves(options.cutoutLeaves().get());
    final long start = System.nanoTime();
    Land land = this.pipeline.land();
    int tileSize = tileSize();
    land.open(
        new Land.Opening(
            level.getMinSectionY(),
            level.getMaxSectionY(),
            BuilderThreads.COUNT,
            ThoriumConfig.get().ramCacheBytes(),
            tileSize));
    this.manager = new SectionManager(level, mesher(options, tileSize), land);
    this.manager.scanLoadedChunks(
        Minecraft.getInstance().gameRenderer.mainCamera().position(),
        options.getEffectiveRenderDistance());
    HiZ.INSTANCE.reset();
    long took = Duration.ofNanos(System.nanoTime() - start).toMillis();
    Thorium.LOGGER.info("Thorium terrain reset in {} ms", took);
  }

  /** Repeating copies are made of textures as large as that of stone. */
  private static int tileSize() {
    return Minecraft.getInstance()
        .getAtlasManager()
        .getAtlasOrThrow(AtlasIds.BLOCKS)
        .getSprite(USUAL)
        .contents()
        .width();
  }

  private static ThoriumMesher mesher(Options options, int tileSize) {
    ModelManager models = Minecraft.getInstance().getModelManager();
    ThoriumMesher.Looks looks =
        new ThoriumMesher.Looks(
            new BlockStateTable(models.getBlockStateModelSet(), options.cutoutLeaves().get()),
            Minecraft.getInstance().getBlockColors(),
            models.getFluidStateModelSet(),
            options.ambientOcclusion().get());
    return new ThoriumMesher(looks, new SpriteRegistry(tileSize, Builds::texture));
  }

  /** Drops the world that was left. */
  public void closeLevel() {
    if (this.manager != null) {
      this.manager.close();
      this.manager = null;
    }
  }

  /** Has a section built again because something in it changed. */
  public void markDirty(int sx, int sy, int sz, boolean playerChanged) {
    if (this.manager != null) {
      this.manager.markDirty(SectionPos.of(sx, sy, sz), playerChanged);
    }
  }

  /** A chunk's light has arrived (or a server replaced the chunk in place). */
  public void onChunkLit(int cx, int cz) {
    if (this.manager != null) {
      this.manager.onChunkLit(cx, cz);
    }
  }

  private static void applyChunkChanges(SectionManager manager, ChunkLoadingRenderState chunks) {
    for (LongIterator keys = chunks.removedLoadedChunks.iterator(); keys.hasNext(); ) {
      long key = keys.nextLong();
      manager.onChunkUnloaded(ChunkPos.getX(key), ChunkPos.getZ(key));
    }
    for (LongIterator keys = chunks.addedLoadedChunks.iterator(); keys.hasNext(); ) {
      long key = keys.nextLong();
      manager.onChunkLoaded(ChunkPos.getX(key), ChunkPos.getZ(key));
    }
  }

  /** Finds out what to draw this frame and hands over what was built. */
  public void beginFrame(CameraRenderState camera, ChunkLoadingRenderState chunks) {
    if (this.manager == null || this.pipeline == null) {
      return;
    }
    applyChunkChanges(this.manager, chunks);
    ProjectionCapture.viewProjection(camera, this.viewProjection);
    ProfilerFiller profiler = Profiler.get();
    profiler.push("thorium_chunk_updates");
    this.manager.update(frame(camera.pos, this.pipeline.style()), this.viewProjection);
    profiler.popPush("thorium_visibility");
    SpriteAnimation.nextFrame();
    this.manager.look();
    this.pipeline.prepare(camera.viewRotationMatrix, this.viewProjection);
    profiler.pop();
    String notes = this.pipeline.land().notes();
    if (!notes.isEmpty()) {
      notes.lines().forEach(Thorium.LOGGER::info);
    }
  }

  private static LandFrame frame(Vec3 camera, LandFrame.Style style) {
    ThoriumConfig config = ThoriumConfig.get();
    LandFrame.Limits limits =
        new LandFrame.Limits(
            Minecraft.getInstance().options.getEffectiveRenderDistance(),
            Minecraft.getInstance().smartCull,
            config.lodDistance,
            config.sectionOcclusion);
    return new LandFrame(camera, limits, style, SectionManager.budgetMs(), Util.getMillis());
  }

  /** Called when the frame is done. */
  public void endFrame() {
    if (this.pipeline != null) {
      this.pipeline.endFrame();
    }
  }

  /**
   * {@code sky}: GL name of the sky picture terrain fades into (26.4's improved fog), or 0 for
   * plain fog.
   */
  public void render(RenderTarget target, int sky, boolean translucent) {
    if (this.pipeline == null || this.manager == null) {
      return;
    }
    ProfilerFiller profiler = Profiler.get();
    profiler.push(translucent ? "thorium_draw_translucent" : "thorium_draw_opaque");
    this.pipeline.render(
        new DrawTarget(
            GlIds.texture(target.getColorTexture()),
            GlIds.texture(target.getDepthTexture()),
            target.width,
            target.height,
            sky),
        translucent);
    profiler.pop();
  }

  /** Whether the section around a block has been drawn yet. */
  public boolean isSectionReady(BlockPos pos) {
    return this.manager != null && this.manager.isBuilt(SectionPos.of(pos));
  }

  /** Whether nothing is left to build. */
  public boolean allBuilt() {
    return this.manager == null || this.manager.stats().pendingBuilds() == 0;
  }
}
