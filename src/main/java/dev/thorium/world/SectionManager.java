package dev.thorium.world;

import dev.thorium.Thorium;
import dev.thorium.mesh.ThoriumMesher;
import dev.thorium.misc.FrameProfiler;
import dev.thorium.nativebridge.Builds;
import dev.thorium.nativebridge.Land;
import dev.thorium.nativebridge.LandFrame;
import dev.thorium.nativebridge.LandStats;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

/** Tells the core what happens in the world being played, and sends builders where it asks. */
public final class SectionManager {
  private static final double FRAME_SHARE = 0.12;
  private static final double MIN_BUDGET_MS = 1.5;
  private static final double MAX_BUDGET_MS = 6.0;
  private static final double NANOS_PER_MS = 1.0E6;
  private final ClientLevel level;
  private final ThoriumMesher mesher;
  private final Land land;
  private final BuilderThreads threads = new BuilderThreads();
  private final AtomicBoolean closed = new AtomicBoolean();
  private final AtomicBoolean failedOnce = new AtomicBoolean();

  /** The chests, signs and the like of sections being built, by job, and of those drawn. */
  private final Int2ObjectMap<List<BlockEntity>> coming = new Int2ObjectOpenHashMap<>();

  private final Int2ObjectMap<List<BlockEntity>> drawn = new Int2ObjectOpenHashMap<>();
  private final IntList inView = new IntArrayList();

  SectionManager(ClientLevel level, ThoriumMesher mesher, Land land) {
    this.level = level;
    this.mesher = mesher;
    this.land = land;
  }

  /** What was built so far, and what the last frame drew. */
  public LandStats stats() {
    return this.land.stats();
  }

  /** The chests, signs and the like in the sections in view. */
  public Stream<BlockEntity> blockEntitiesInView() {
    return this.inView
        .intStream()
        .mapToObj(section -> this.drawn.getOrDefault(section, List.of()))
        .flatMap(List::stream);
  }

  void scanLoadedChunks(Vec3 camera, int radius) {
    ChunkPos center = ChunkPos.containing(BlockPos.containing(camera));
    ChunkPos.rangeClosed(center, radius + 1)
        .filter(at ->
            this.level.getChunkSource().getChunk(at.x(), at.z(), ChunkStatus.FULL, false) != null)
        .forEach(at -> this.onChunkLoaded(at.x(), at.z()));
  }

  void onChunkLoaded(int cx, int cz) {
    boolean lit = this.level.getLightEngine().lightOnInColumn(SectionPos.getZeroNode(cx, cz));
    this.tell(cx, cz, lit ? Land.ChunkEvent.CAME_LIT : Land.ChunkEvent.CAME_UNLIT);
  }

  void onChunkLit(int cx, int cz) {
    this.tell(cx, cz, Land.ChunkEvent.LIT);
  }

  void onChunkUnloaded(int cx, int cz) {
    this.tell(cx, cz, Land.ChunkEvent.GONE);
  }

  private void tell(int cx, int cz, Land.ChunkEvent event) {
    this.land.chunk(cx, cz, event, Util.getMillis());
  }

  void markDirty(SectionPos at, boolean playerChanged) {
    this.land.changed(at, playerChanged);
  }

  boolean isBuilt(SectionPos at) {
    return this.land.isBuilt(at);
  }

  /**
   * Time for one kind of chunk work this frame: a share of the frame, so slow machines still load,
   * capped so none stands out.
   */
  static double budgetMs() {
    return Math.clamp(FrameProfiler.frameMs() * FRAME_SHARE, MIN_BUDGET_MS, MAX_BUDGET_MS);
  }

  /** Shows what was built and sends out builders for what changed. */
  void update(LandFrame frame, Matrix4fc viewProjection) {
    Land.Work work = this.land.update(frame, viewProjection);
    for (Land.Taken taken : work.taken()) {
      List<BlockEntity> found = this.coming.remove(taken.job());
      if (found != null && taken.used()) {
        this.drawn.put(taken.section(), found);
      }
    }
    long deadline = System.nanoTime() + (long) (frame.budgetMs() * NANOS_PER_MS);
    ConcurrentMap<SectionPos, SectionSource> sources = new ConcurrentHashMap<>();
    int left = work.builders();
    for (Land.Candidate section : work.candidates()) {
      if (this.isAirOnly(section.pos())) {
        this.land.isAir(section.section());
      } else if (section.edited() || (left > 0 && System.nanoTime() < deadline)) {
        left--;
        this.sendBuilder(section, sources);
      }
    }
  }

  private boolean isAirOnly(SectionPos at) {
    LevelChunk chunk =
        this.level.getChunkSource().getChunk(at.x(), at.z(), ChunkStatus.FULL, false);
    if (chunk == null) {
      return false;
    }
    LevelChunkSection[] sections = chunk.getSections();
    int index = this.level.getSectionIndexFromSectionY(at.y());
    return index >= 0 && index < sections.length && sections[index].hasOnlyAir();
  }

  /**
   * Copies the blocks now, on this thread: waiting for helpers that share the processor's cores
   * made some frames far longer.
   */
  private void sendBuilder(
      Land.Candidate section, ConcurrentMap<SectionPos, SectionSource> sources) {
    SectionSnapshot snapshot = SectionSnapshot.capture(this.level, section.pos(), sources);
    int job = this.land.sendBuilder(section.section(), !snapshot.blockEntities.isEmpty());
    this.coming.put(job, snapshot.blockEntities);
    this.threads.run(
        section.edited(),
        () -> {
          if (!this.closed.get()) {
            CompletableFuture.runAsync(() -> this.mesher.build(job, snapshot), Runnable::run)
                .exceptionally(e -> this.failed(job, section.pos(), e))
                .join();
          }
        });
  }

  /** A hole in the world is better than a crash. */
  private Void failed(int job, SectionPos at, Throwable cause) {
    if (this.failedOnce.compareAndSet(false, true)) {
      Thorium.LOGGER.error("Thorium failed to build section {}", at, cause);
    }
    Builds.fail(job);
    return null;
  }

  /** Finds out what shows this frame. */
  void look() {
    this.inView.clear();
    this.land.look(this.mesher.sprites()::see, this.inView::add);
  }

  void close() {
    this.closed.set(true);
    this.mesher.sprites().close();
    this.threads.close();
    this.land.close();
  }
}
