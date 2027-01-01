package dev.thorium.world;

import dev.thorium.config.ThoriumConfig;
import dev.thorium.mesh.MeshCache;
import dev.thorium.mesh.ThoriumMesher;
import dev.thorium.misc.FrameProfiler;
import dev.thorium.nativebridge.NativeCore;
import dev.thorium.render.TerrainStorage;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Util;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Keeps the sections of the loaded chunks and has them built whenever they change. */
public final class SectionManager {
  /** Long enough ago that a section drawn again doesn't fade in again. */
  private static final long FADED_MS = 100_000L;

  private static final double FRAME_SHARE = 0.12;
  private static final double MIN_BUDGET_MS = 1.5;
  private static final double MAX_BUDGET_MS = 6.0;
  private static final double NANOS_PER_MS = 1.0E6;
  private final ClientLevel level;
  private final ThoriumMesher mesher;
  private final TerrainStorage storage;
  private final SectionMap sections = new SectionMap();
  private final LoadedChunks chunks = new LoadedChunks();
  private final BuildQueue queue =
      new BuildQueue(
          this.sections,
          section -> this.chunks.holds(section.chunkX, section.chunkZ),
          section -> this.chunks.withNeighbors(section.chunkX, section.chunkZ));
  private final BuilderThreads threads = new BuilderThreads();
  private final FarDetail farDetail = new FarDetail();
  private final MeshCache meshCache = new MeshCache(ThoriumConfig.get().ramCacheBytes());
  private final SectionBuilder builder;
  private final TranslucentSorter sorter;

  @Nullable
  private final NativeGraph nativeGraph = NativeCore.get() == null ? null : new NativeGraph();

  SectionManager(ClientLevel level, ThoriumMesher mesher, TerrainStorage storage) {
    this.level = level;
    this.mesher = mesher;
    this.storage = storage;
    this.builder = new SectionBuilder(level, mesher, this.meshCache, this.threads);
    this.sorter = new TranslucentSorter(this.sections, storage, this.threads);
  }

  @Nullable NativeGraph nativeGraph() {
    return this.nativeGraph;
  }

  SectionMap sections() {
    return this.sections;
  }

  ThoriumMesher mesher() {
    return this.mesher;
  }

  /** The finished meshes kept for reuse. */
  public MeshCache meshCache() {
    return this.meshCache;
  }

  /** What was built so far. */
  public BuildStats stats() {
    return this.builder.stats();
  }

  /** Builds that can happen now, without the ring of chunks still waiting for neighbours. */
  public int activeBuilds() {
    return this.queue.ready() + this.builder.inFlight();
  }

  /** How many sections still wait to be built. */
  public int pendingBuilds() {
    return this.activeBuilds() + this.queue.waiting();
  }

  void scanLoadedChunks(Vec3 camera, int radius) {
    ChunkPos center = ChunkPos.containing(BlockPos.containing(camera));
    ChunkPos.rangeClosed(center, radius + 1)
        .filter(at ->
            this.level.getChunkSource().getChunk(at.x(), at.z(), ChunkStatus.FULL, false) != null)
        .forEach(at -> this.onChunkLoaded(at.x(), at.z()));
  }

  /**
   * Chunks come first and their light a moment later: building waits for the light, or it would all
   * be done twice.
   */
  void onChunkLoaded(int cx, int cz) {
    if (this.level.getLightEngine().lightOnInColumn(SectionPos.getZeroNode(cx, cz))) {
      this.addChunk(cx, cz);
    } else {
      this.chunks.waitForLight(cx, cz);
    }
  }

  void onChunkLit(int cx, int cz) {
    boolean waited = this.chunks.lit(cx, cz);
    if (this.chunks.holds(cx, cz)) {
      // A chunk already drawn was replaced: everything it touches may have changed.
      this.forEachAround(cx, cz, section -> this.markDirty(section, false));
    } else if (waited) {
      this.addChunk(cx, cz);
    }
  }

  private void addChunk(int cx, int cz) {
    if (!this.chunks.add(cx, cz)) {
      return;
    }
    for (int sy = this.level.getMinSectionY(); sy <= this.level.getMaxSectionY(); sy++) {
      if (this.sections.get(cx, sy, cz) == null) {
        ThoriumSection section = this.sections.add(cx, sy, cz);
        if (this.nativeGraph != null) {
          this.nativeGraph.add(section);
        }
      }
    }
    this.forEachAround(
        cx,
        cz,
        section -> {
          // Rebuild once, when the last neighbour is there, and only what was built without it.
          boolean own = section.chunkX == cx && section.chunkZ == cz;
          if (own
              || ((!section.built || section.builtEarly)
                  && this.chunks.withNeighbors(section.chunkX, section.chunkZ))) {
            this.markDirty(section, false);
          }
        });
  }

  void onChunkUnloaded(int cx, int cz) {
    if (!this.chunks.remove(cx, cz)) {
      return;
    }
    for (int sy = this.level.getMinSectionY(); sy <= this.level.getMaxSectionY(); sy++) {
      this.queue.remove(SectionPos.asLong(cx, sy, cz));
      ThoriumSection section = this.sections.remove(cx, sy, cz);
      if (section != null) {
        this.storage.release(section);
        if (this.nativeGraph != null) {
          this.nativeGraph.remove(section);
        }
      }
    }
    // Should this chunk come back changed, its neighbours' edges have to follow.
    this.forEachAround(cx, cz, section -> section.builtEarly = true);
  }

  /** Every section of this chunk and the eight around it. */
  private void forEachAround(int cx, int cz, Consumer<ThoriumSection> action) {
    for (int i = 0; i < 9; i++) {
      for (int sy = this.level.getMinSectionY(); sy <= this.level.getMaxSectionY(); sy++) {
        ThoriumSection section = this.sections.get(cx - 1 + i % 3, sy, cz - 1 + i / 3);
        if (section != null) {
          action.accept(section);
        }
      }
    }
  }

  void markDirty(int sx, int sy, int sz, boolean playerChanged) {
    ThoriumSection section = this.sections.get(sx, sy, sz);
    if (section != null) {
      this.markDirty(section, playerChanged);
    }
  }

  private void markDirty(ThoriumSection section, boolean playerChanged) {
    section.version++;
    section.dirty = true;
    section.playerDirty |= playerChanged;
    this.queue.add(section, playerChanged);
  }

  void update(View view, Collection<ThoriumSection> visible) {
    final Vec3 camera = view.camera();
    this.chunks.overdue().forEach(chunk -> this.addChunk(chunk.x(), chunk.z()));
    ProfilerFiller profiler = Profiler.get();
    profiler.push("upload_built");
    long deadline = deadline();
    this.applyBuilt(deadline);
    this.sorter.apply(deadline);
    profiler.popPush("schedule_builds");
    this.farDetail.update(this.sections, camera, section -> this.markDirty(section, false));
    this.startBuilds(view, visible);
    profiler.popPush("schedule_sorts");
    this.sorter.schedule(camera, visible);
    profiler.pop();
  }

  /**
   * Time for one kind of chunk work this frame: a share of the frame, so slow machines still load,
   * capped so none stands out.
   */
  private static long deadline() {
    return System.nanoTime()
        + (long)
            (Math.clamp(FrameProfiler.frameMs() * FRAME_SHARE, MIN_BUDGET_MS, MAX_BUDGET_MS)
                * NANOS_PER_MS);
  }

  private void applyBuilt(long deadline) {
    SectionBuilder.Result result = this.builder.next(deadline);
    while (result != null) {
      ThoriumSection section = result.section();
      if (this.sections.holds(section) && result.version() >= section.appliedVersion) {
        long now = Util.getMillis();
        this.storage.upload(
            section, result.mesh(), section.built || section.hasGeometry() ? now - FADED_MS : now);
        section.take(result.mesh());
        this.finish(section, result.version());
      }
      result = this.builder.next(deadline);
    }
  }

  private void finish(ThoriumSection section, int version) {
    section.appliedVersion = version;
    section.built = true;
    if (this.nativeGraph != null) {
      this.nativeGraph.setVisibility(section);
    }
  }

  private void startBuilds(View view, Collection<ThoriumSection> visible) {
    BuildQueue.Batch batch = this.queue.next(view, visible, this.builder.inFlight());
    ConcurrentMap<SectionPos, SectionSource> sources = new ConcurrentHashMap<>();
    long deadline = deadline();
    int left = batch.limit();
    for (ThoriumSection section : batch.sections()) {
      if (this.isAirOnly(section)) {
        this.markClean(section);
        this.storage.release(section);
        section.visibility = ThoriumSection.ALL_VISIBLE;
        section.blockEntities = List.of();
        this.finish(section, section.version);
      } else if (section.playerDirty || (left > 0 && System.nanoTime() < deadline)) {
        left--;
        final boolean edited = section.playerDirty;
        this.markClean(section);
        section.lastBuildMs = Util.getMillis();
        section.lodWanted = FarDetail.wanted(section, view.camera());
        if (!section.built && section.builtEarly) {
          this.builder.stats().addEarly();
        }
        this.builder.start(section, view.camera(), edited, sources);
      }
    }
  }

  private void markClean(ThoriumSection section) {
    this.queue.remove(section.key);
    section.dirty = false;
    section.playerDirty = false;
    section.builtEarly = !this.chunks.withNeighbors(section.chunkX, section.chunkZ);
  }

  private boolean isAirOnly(ThoriumSection section) {
    LevelChunk chunk =
        this.level
            .getChunkSource()
            .getChunk(section.chunkX, section.chunkZ, ChunkStatus.FULL, false);
    if (chunk == null) {
      return false;
    }
    LevelChunkSection[] chunkSections = chunk.getSections();
    int index = this.level.getSectionIndexFromSectionY(section.sectionY);
    return index >= 0 && index < chunkSections.length && chunkSections[index].hasOnlyAir();
  }

  void close() {
    this.builder.close();
    this.threads.close();
    this.meshCache.clear();
    if (this.nativeGraph != null) {
      this.nativeGraph.close();
    }
    this.sections.all().forEach(this.storage::release);
    this.sections.clear();
  }
}
