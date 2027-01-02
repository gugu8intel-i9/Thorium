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
import dev.thorium.mesh.MaterialRegistry;
import dev.thorium.mesh.SpriteRegistry;
import dev.thorium.mesh.ThoriumMesher;
import dev.thorium.render.DrawTarget;
import dev.thorium.render.ProjectionCapture;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.render.TerrainStorage;
import dev.thorium.render.TerrainTuner;
import it.unimi.dsi.fastutil.longs.LongIterator;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ChunkLoadingRenderState;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.LeavesBlock;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/** Thorium's side of the world being played: its sections and what draws them. */
public final class ThoriumWorld {
  public static final ThoriumWorld INSTANCE = new ThoriumWorld();
  @Nullable private Boolean active;
  @Nullable private TerrainStorage storage;
  @Nullable private TerrainPipeline pipeline;
  private final SectionCuller culler = new SectionCuller();
  @Nullable private SectionManager manager;
  private final SectionGraph graph = new SectionGraph();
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

  /** Null until the first world. */
  @Nullable TerrainStorage storage() {
    return this.storage;
  }

  /** The sections in view this frame, nearest first. */
  public List<ThoriumSection> visibleSections() {
    return this.graph.visible();
  }

  /** Starts from nothing, for a new world or settings. */
  public void reset(ClientLevel level, Options options) {
    this.closeLevel();
    if (this.storage == null) {
      this.pipeline = new TerrainPipeline();
      this.storage = this.pipeline.storage();
      TerrainTuner.INSTANCE.applySaved(this.pipeline);
    }

    LeavesBlock.setCutoutLeaves(options.cutoutLeaves().get());
    final long start = System.nanoTime();
    this.manager = new SectionManager(level, mesher(options, this.storage), this.storage);
    this.manager.scanLoadedChunks(
        Minecraft.getInstance().gameRenderer.mainCamera().position(),
        options.getEffectiveRenderDistance());
    HiZ.INSTANCE.reset();
    long took = Duration.ofNanos(System.nanoTime() - start).toMillis();
    Thorium.LOGGER.info("Thorium terrain reset in {} ms", took);
  }

  private static ThoriumMesher mesher(Options options, TerrainStorage storage) {
    ModelManager models = Minecraft.getInstance().getModelManager();
    ThoriumMesher.Looks looks =
        new ThoriumMesher.Looks(
            new BlockStateTable(models.getBlockStateModelSet(), options.cutoutLeaves().get()),
            Minecraft.getInstance().getBlockColors(),
            models.getFluidStateModelSet(),
            options.ambientOcclusion().get());
    SpriteRegistry sprites = new SpriteRegistry(storage.tileLimits());
    MaterialRegistry materials = new MaterialRegistry();
    storage.useMaterials(materials, sprites);
    return new ThoriumMesher(looks, new ThoriumMesher.Registries(sprites, materials));
  }

  /** Drops the world that was left. */
  public void closeLevel() {
    if (this.manager != null) {
      this.manager.close();
      this.manager = null;
    }

    this.graph.visible().clear();
  }

  /** Has a section built again because something in it changed. */
  public void markDirty(int sx, int sy, int sz, boolean playerChanged) {
    if (this.manager != null) {
      this.manager.markDirty(sx, sy, sz, playerChanged);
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
    View view = View.of(camera.pos, Minecraft.getInstance().options.getEffectiveRenderDistance());
    List<ThoriumSection> visible = this.graph.visible();
    ProfilerFiller profiler = Profiler.get();
    profiler.push("thorium_chunk_updates");
    this.manager.update(view, visible);
    profiler.popPush("thorium_visibility");
    ProjectionCapture.viewProjection(camera, this.viewProjection);
    this.graph.update(
        this.manager, new Look(view, this.viewProjection, Minecraft.getInstance().smartCull));
    profiler.popPush("thorium_residency");
    this.pipeline.storage().beginFrame(visible, camera.pos);
    profiler.popPush("thorium_draw_lists");
    this.culler.cull(visible, this.viewProjection);
    this.pipeline.prepare(visible, camera.pos, camera.viewRotationMatrix, this.viewProjection);
    profiler.pop();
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
    SectionManager manager = this.manager;
    if (manager == null) {
      return false;
    }

    ThoriumSection section =
        manager
            .sections()
            .get(
                SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getY()),
                SectionPos.blockToSectionCoord(pos.getZ()));
    return section != null && section.built;
  }

  /** Whether nothing is left to build. */
  public boolean allBuilt() {
    return this.manager == null || this.manager.pendingBuilds() == 0;
  }
}
