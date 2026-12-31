package dev.thorium.world;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.mesh.Dir;
import dev.thorium.mesh.MeshCache;
import dev.thorium.mesh.RadixSort;
import dev.thorium.mesh.ThoriumMesh;
import dev.thorium.mesh.ThoriumMesher;
import dev.thorium.misc.GpuProfiler;
import dev.thorium.nativebridge.NativeCore;
import dev.thorium.render.TerrainStorage;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.multiplayer.ClientLevel;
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

public final class SectionManager {
   private static final int THREADS = Math.clamp((long)(Runtime.getRuntime().availableProcessors() - 2), 1, 8);
   private static final int MAX_CAPTURES_PER_FRAME = 96;
   private static final long REBUILD_INTERVAL_MS = 50L;
   private static final long BATCH_NANOS = 60_000_000L;
   private static final long SPREAD_NANOS = 400_000_000L;
   private static final int URGENT_SECTIONS = 3;
   private long lastBatch;
   private static final boolean DISTANCE_ONLY = Boolean.getBoolean("thorium.distanceOnlyBuilds");
   private static final boolean NO_EARLY_BUILDS = Boolean.getBoolean("thorium.noEarlyBuilds");
   private static final int QUEUE_PER_THREAD = 24;
   private static final double NEAR_SORT_DISTANCE_SQR = 2304.0;
   private final ClientLevel level;
   private final ThoriumMesher mesher;
   private final TerrainStorage storage;
   private final Long2ObjectOpenHashMap<ThoriumSection> sections = new Long2ObjectOpenHashMap();
   private final LongOpenHashSet loadedChunks = new LongOpenHashSet();
   private final Long2LongOpenHashMap unlit = new Long2LongOpenHashMap();
   private static final long LIGHT_WAIT_MS = 1000L;
   private final LongOpenHashSet dirty = new LongOpenHashSet();
   private final LongOpenHashSet waiting = new LongOpenHashSet();
   private int waitCamX = Integer.MIN_VALUE;
   private int waitCamZ = Integer.MIN_VALUE;
   private final ExecutorService executor;
   private final ConcurrentLinkedQueue<SectionManager.BuildResult> results = new ConcurrentLinkedQueue<>();
   private final ConcurrentLinkedQueue<SectionManager.BuildResult> edited = new ConcurrentLinkedQueue<>();
   private boolean editsPending;
   private final ConcurrentLinkedQueue<SectionManager.SortResult> sortResults = new ConcurrentLinkedQueue<>();
   private final AtomicInteger inFlight = new AtomicInteger();
   private final int minSectionY;
   private final int maxSectionY;
   private volatile boolean closed;
   private boolean graphChanged = true;
   private boolean failedOnce;
   public int statBuildsQueued;
   public int statBuiltEarly;
   public int statBuiltTotal;
   public long statMeshNanosTotal;
   public long statQuadsTotal;
   public long statMergeInput;
   public long statMergeOutput;
   public final MeshCache meshCache;
   @Nullable
   private final NativeGraph nativeGraph;

   @Nullable
   public NativeGraph nativeGraph() {
      return this.nativeGraph;
   }

   public SectionManager(ClientLevel level, ThoriumMesher mesher, TerrainStorage storage) {
      NativeCore core = NativeCore.get();
      this.nativeGraph = core == null ? null : new NativeGraph(core);
      this.meshCache = new MeshCache(ThoriumConfig.get().ramCacheBytes());
      this.level = level;
      this.mesher = mesher;
      this.storage = storage;
      this.minSectionY = level.getMinSectionY();
      this.maxSectionY = level.getMaxSectionY();
      AtomicInteger threadIndex = new AtomicInteger();
      this.executor = new ThreadPoolExecutor(THREADS, THREADS, 0L, TimeUnit.MILLISECONDS, new PriorityBlockingQueue<>(), runnable -> {
         Thread thread = new Thread(() -> {
            if (core != null) {
               core.backgroundThread();
            }

            runnable.run();
         }, "Thorium Chunk Builder " + threadIndex.incrementAndGet());
         thread.setDaemon(true);
         thread.setPriority(4);
         return thread;
      });
   }

   public Long2ObjectOpenHashMap<ThoriumSection> sections() {
      return this.sections;
   }

   public ThoriumMesher mesher() {
      return this.mesher;
   }

   public boolean consumeGraphChanged() {
      boolean changed = this.graphChanged;
      this.graphChanged = false;
      return changed;
   }

   /** Builds that can happen now, without the ring of chunks still waiting for neighbours. */
   public int activeBuilds() {
      return this.dirty.size() + this.inFlight.get();
   }

   public int pendingBuilds() {
      return this.dirty.size() + this.waiting.size() + this.inFlight.get();
   }

   public void scanLoadedChunks(Vec3 camera, int radius) {
      int ccx = SectionPos.blockToSectionCoord(camera.x);
      int ccz = SectionPos.blockToSectionCoord(camera.z);

      for (int cx = ccx - radius - 1; cx <= ccx + radius + 1; cx++) {
         for (int cz = ccz - radius - 1; cz <= ccz + radius + 1; cz++) {
            if (this.level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false) != null) {
               this.onChunkLoaded(cx, cz);
            }
         }
      }
   }

   /** Chunks come first and their light a moment later: building waits for the light, or it would all be done twice. */
   public void onChunkLoaded(int cx, int cz) {
      if (this.level.getLightEngine().lightOnInColumn(SectionPos.getZeroNode(cx, cz))) {
         this.addChunk(cx, cz);
      } else {
         this.unlit.put(ChunkPos.pack(cx, cz), Util.getMillis());
      }
   }

   public void onChunkLit(int cx, int cz) {
      if (!this.loadedChunks.contains(ChunkPos.pack(cx, cz))) {
         if (this.unlit.containsKey(ChunkPos.pack(cx, cz))) {
            this.addChunk(cx, cz);
         }
      } else {
         this.unlit.remove(ChunkPos.pack(cx, cz));
         // A chunk already drawn was replaced: everything it touches may have changed.
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               for (int sy = this.minSectionY; sy <= this.maxSectionY; sy++) {
                  this.markDirty(cx + dx, sy, cz + dz, false);
               }
            }
         }
      }
   }

   /** Light that never comes must not leave a hole in the world. */
   private void addOverdueChunks() {
      if (!this.unlit.isEmpty()) {
         long now = Util.getMillis();

         for (long pos : this.unlit.keySet().toLongArray()) {
            if (now - this.unlit.get(pos) > LIGHT_WAIT_MS) {
               this.addChunk(ChunkPos.getX(pos), ChunkPos.getZ(pos));
            }
         }
      }
   }

   private void addChunk(int cx, int cz) {
      this.unlit.remove(ChunkPos.pack(cx, cz));
      if (this.loadedChunks.add(ChunkPos.pack(cx, cz))) {
         for (int sy = this.minSectionY; sy <= this.maxSectionY; sy++) {
            this.getOrCreate(cx, sy, cz);
         }

         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               // Rebuild once, when the last neighbour is there, and only what was built without it.
               boolean own = dx == 0 && dz == 0;
               if (own || this.neighborsLoaded(cx + dx, cz + dz)) {
                  for (int sy = this.minSectionY; sy <= this.maxSectionY; sy++) {
                     ThoriumSection section = (ThoriumSection)this.sections.get(SectionPos.asLong(cx + dx, sy, cz + dz));
                     if (section != null && (own || !section.built || section.builtEarly)) {
                        this.markDirty(cx + dx, sy, cz + dz, false);
                     }
                  }
               }
            }
         }

         this.graphChanged = true;
      }
   }

   public void onChunkUnloaded(int cx, int cz) {
      this.unlit.remove(ChunkPos.pack(cx, cz));
      if (this.loadedChunks.remove(ChunkPos.pack(cx, cz))) {
         for (int sy = this.minSectionY; sy <= this.maxSectionY; sy++) {
            long key = SectionPos.asLong(cx, sy, cz);
            ThoriumSection section = (ThoriumSection)this.sections.remove(key);
            if (section != null) {
               this.storage.release(section);
               if (this.nativeGraph != null) {
                  this.nativeGraph.remove(section);
               }

               for (int d = 0; d < 6; d++) {
                  ThoriumSection n = section.neighbors[d];
                  if (n != null) {
                     n.neighbors[d ^ 1] = null;
                  }
               }
            }

            this.dirty.remove(key);
            this.waiting.remove(key);

            // Should this chunk come back changed, its neighbours' edges have to follow.
            for (int dx = -1; dx <= 1; dx++) {
               for (int dz = -1; dz <= 1; dz++) {
                  ThoriumSection n = (ThoriumSection)this.sections.get(SectionPos.asLong(cx + dx, sy, cz + dz));
                  if (n != null) {
                     n.builtEarly = true;
                  }
               }
            }
         }

         this.graphChanged = true;
      }
   }

   private ThoriumSection getOrCreate(int sx, int sy, int sz) {
      long key = SectionPos.asLong(sx, sy, sz);
      ThoriumSection section = (ThoriumSection)this.sections.get(key);
      if (section == null) {
         section = new ThoriumSection(sx, sy, sz);
         this.sections.put(key, section);

         for (int d = 0; d < 6; d++) {
            ThoriumSection n = (ThoriumSection)this.sections.get(SectionPos.asLong(sx + Dir.DX[d], sy + Dir.DY[d], sz + Dir.DZ[d]));
            section.neighbors[d] = n;
            if (n != null) {
               n.neighbors[d ^ 1] = section;
            }
         }

         if (this.nativeGraph != null) {
            this.nativeGraph.add(section);
         }
      }

      return section;
   }

   public void markDirty(int sx, int sy, int sz, boolean playerChanged) {
      if (sy >= this.minSectionY && sy <= this.maxSectionY) {
         long key = SectionPos.asLong(sx, sy, sz);
         ThoriumSection section = (ThoriumSection)this.sections.get(key);
         if (section != null) {
            section.version++;
            section.dirty = true;
            section.playerDirty |= playerChanged;
            this.editsPending |= playerChanged;
            this.waiting.remove(key);
            this.dirty.add(key);
         }
      }
   }

   private boolean neighborsLoaded(int cx, int cz) {
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            if (!this.loadedChunks.contains(ChunkPos.pack(cx + dx, cz + dz))) {
               return false;
            }
         }
      }

      return true;
   }

   public void update(Vec3 camera, int renderDistance, Collection<ThoriumSection> visible) {
      this.addOverdueChunks();
      ProfilerFiller profiler = Profiler.get();
      profiler.push("upload_built");
      this.applyResults();
      profiler.popPush("schedule_builds");
      this.scheduleBuilds(camera, renderDistance, visible);
      profiler.popPush("schedule_sorts");
      this.scheduleSorts(camera, visible);
      profiler.pop();
   }

   /** Time for one kind of chunk work this frame: a share of the frame, so slow machines still load, capped so none stands out. */
   private static long budgetNanos(double share, double minMs, double maxMs) {
      return (long)(Math.clamp(GpuProfiler.cpuFrameMs * share, minMs, maxMs) * 1.0E6);
   }

   private void applyResults() {
      long now = Util.getMillis();
      long deadline = System.nanoTime() + budgetNanos(0.12, 1.5, 6.0);

      // Blocks the player changed always show at once; the rest of a burst is spread over the next frames.
      SectionManager.BuildResult result;
      while ((result = this.edited.poll()) != null || System.nanoTime() < deadline && (result = this.results.poll()) != null) {
         this.inFlight.decrementAndGet();
         ThoriumSection section = result.section;
         if (this.sections.get(section.key) == section && result.version >= section.appliedVersion) {
            ThoriumMesh mesh = result.mesh;
            boolean hadGeometry = section.hasGeometry();
            this.storage.upload(section, mesh, !hadGeometry && !section.built ? now : now - 100000L);
            if (section.visibility != mesh.visibility || !section.built) {
               this.graphChanged = true;
            }

            section.visibility = mesh.visibility;
            section.gridGroupCounts = mesh.gridGroupCounts;
            section.groupBoxes = mesh.groupBoxes;
            section.allBox = mesh.allBox;
            section.occluders = mesh.occluders;
            if (this.nativeGraph != null) {
               this.nativeGraph.setVisibility(section);
            }

            section.blockEntities = mesh.blockEntities;
            section.animated = mesh.animated;
            section.flatTranslucent = mesh.flatTranslucent();
            section.lodBuilt = mesh.lod;
            section.appliedVersion = result.version;
            section.built = true;
         }
      }

      SectionManager.SortResult sort;
      while (System.nanoTime() < deadline && (sort = this.sortResults.poll()) != null) {
         ThoriumSection section = sort.section;
         section.sortQueued = false;
         if (this.sections.get(section.key) == section && section.hasGeometry() && section.freeQuads[2] == sort.order.length) {
            this.storage.uploadIndices(section, sort.order);
         }
      }
   }

   private int lodCamX = Integer.MIN_VALUE;
   private int lodCamY;
   private int lodCamZ;
   private int lodDistanceSeen = -1;

   /** Sections that crossed the simple-far-chunk distance get rebuilt (8 blocks of slack so walking doesn't flicker). */
   private void updateLod(Vec3 camera) {
      int distance = dev.thorium.config.ThoriumConfig.get().lodDistance;
      int cx = (int)Math.floor(camera.x) >> 3;
      int cy = (int)Math.floor(camera.y) >> 3;
      int cz = (int)Math.floor(camera.z) >> 3;
      if (cx == this.lodCamX && cy == this.lodCamY && cz == this.lodCamZ && distance == this.lodDistanceSeen) {
         return;
      }
      this.lodCamX = cx;
      this.lodCamY = cy;
      this.lodCamZ = cz;
      this.lodDistanceSeen = distance;
      for (ThoriumSection section : this.sections.values()) {
         boolean wanted = this.lodFor(section, camera, distance);
         section.lodWanted = wanted;
         if (!section.hasGeometry() && section.ramCopy == null) {
            section.lodBuilt = wanted; // nothing to draw: the same at any distance
         } else if (section.built && wanted != section.lodBuilt && !section.dirty) {
            this.markDirty(section.x, section.y, section.z, false);
         }
      }
   }

   private boolean lodFor(ThoriumSection section, Vec3 camera, int distance) {
      if (distance <= 0) {
         return false;
      }
      double dx = section.minBlockX() + 8 - camera.x;
      double dy = section.minBlockY() + 8 - camera.y;
      double dz = section.minBlockZ() + 8 - camera.z;
      double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
      return section.built ? (section.lodBuilt ? d > distance - 8 : d > distance + 8) : d > distance;
   }

   private void scheduleBuilds(Vec3 camera, int renderDistance, Collection<ThoriumSection> visible) {
      this.updateLod(camera);
      int camX = SectionPos.blockToSectionCoord(camera.x);
      int camY = SectionPos.blockToSectionCoord(camera.y);
      int camZ = SectionPos.blockToSectionCoord(camera.z);
      if ((camX != this.waitCamX || camZ != this.waitCamZ) && !this.waiting.isEmpty()) {
         this.dirty.addAll(this.waiting);
         this.waiting.clear();
      }

      this.waitCamX = camX;
      this.waitCamZ = camZ;

      for (ThoriumSection section : visible) {
         if (!section.built && this.waiting.remove(section.key)) {
            this.dirty.add(section.key);
         }
      }

      int capacity = THREADS * 24 - this.inFlight.get();
      // Looking through every waiting chunk costs time, so refill the builders' queue in batches, not every frame.
      long sinceBatch = System.nanoTime() - this.lastBatch;
      if ((this.editsPending || capacity >= THREADS * 12 && sinceBatch >= BATCH_NANOS) && !this.dirty.isEmpty()) {
         this.editsPending = false;
         this.lastBatch = System.nanoTime();
         List<ThoriumSection> candidates = new ArrayList<>();
         List<ThoriumSection> offscreen = new ArrayList<>();
         long now = Util.getMillis();
         int seen = SectionGraph.lastStamp();
         LongIterator iterator = this.dirty.iterator();

         while (iterator.hasNext()) {
            long key = iterator.nextLong();
            ThoriumSection sectionx = (ThoriumSection)this.sections.get(key);
            if (sectionx == null) {
               iterator.remove();
            } else {
               boolean inRange = Math.abs(sectionx.x - camX) <= renderDistance + 1 && Math.abs(sectionx.z - camZ) <= renderDistance + 1;
               if (!inRange || !this.neighborsLoaded(sectionx.x, sectionx.z)) {
                  boolean early = inRange
                     && !DISTANCE_ONLY
                     && !NO_EARLY_BUILDS
                     && sectionx.seenStamp == seen
                     && !sectionx.built
                     && insideFog(sectionx, camera, renderDistance)
                     && this.loadedChunks.contains(ChunkPos.pack(sectionx.x, sectionx.z));
                  if (!early) {
                     iterator.remove();
                     this.waiting.add(key);
                     continue;
                  }
               }

               if (sectionx.playerDirty || !sectionx.built || now - sectionx.lastBuildMs >= 50L) {
                  if (sectionx.built && !sectionx.playerDirty && sectionx.seenStamp != seen && !DISTANCE_ONLY) {
                     offscreen.add(sectionx);
                  } else {
                     candidates.add(sectionx);
                  }
               }
            }
         }

         if (candidates.isEmpty() && this.inFlight.get() < THREADS) {
            candidates = offscreen;
         }

         candidates.sort((a, b) -> {
            if (a.playerDirty != b.playerDirty) {
               return a.playerDirty ? -1 : 1;
            } else {
               boolean va = a.seenStamp == seen && !DISTANCE_ONLY;
               boolean vb = b.seenStamp == seen && !DISTANCE_ONLY;
               if (va != vb) {
                  return va ? -1 : 1;
               } else {
                  return Integer.compare(distanceSqr(a, camX, camY, camZ), distanceSqr(b, camX, camY, camZ));
               }
            }
         });
         int frameLimit = Math.min(capacity, MAX_CAPTURES_PER_FRAME);
         // A row of chunks arrives while Minecraft is busy loading it. Building it all at once too makes that frame slow,
         // so far-off pieces are spread evenly over the next frames. Big backlogs still go at full speed.
         if (candidates.stream().noneMatch(s -> !s.built && distanceSqr(s, camX, camY, camZ) <= URGENT_SECTIONS * URGENT_SECTIONS)) {
            frameLimit = Math.min(frameLimit, Math.max(2, (int)(candidates.size() * Math.min(sinceBatch, SPREAD_NANOS) / SPREAD_NANOS)));
         }

         int scheduled = 0;
         // Copied here, on this thread: waiting for helpers that share the processor's cores made some frames far longer.
         long deadline = System.nanoTime() + budgetNanos(0.12, 1.5, 6.0);
         ConcurrentHashMap<Long, SectionSource> cache = new ConcurrentHashMap<>();

         for (ThoriumSection sectionx : candidates) {
            if (this.isAirOnly(sectionx)) {
               this.dirty.remove(sectionx.key);
               sectionx.dirty = false;
               sectionx.playerDirty = false;
               this.storage.release(sectionx);
               if (sectionx.visibility != 68719476735L || !sectionx.built) {
                  this.graphChanged = true;
               }

               sectionx.visibility = 68719476735L;
               if (this.nativeGraph != null) {
                  this.nativeGraph.setVisibility(sectionx);
               }

               sectionx.blockEntities = List.of();
               sectionx.appliedVersion = sectionx.version;
               sectionx.built = true;
               sectionx.builtEarly = !this.neighborsLoaded(sectionx.x, sectionx.z);
            } else if (scheduled < frameLimit && System.nanoTime() < deadline || sectionx.playerDirty) {
               boolean edited = sectionx.playerDirty;
               this.dirty.remove(sectionx.key);
               sectionx.dirty = false;
               sectionx.playerDirty = false;
               sectionx.queuedVersion = sectionx.version;
               sectionx.lastBuildMs = now;
               sectionx.lodWanted = this.lodFor(sectionx, camera, dev.thorium.config.ThoriumConfig.get().lodDistance);
               sectionx.builtEarly = !this.neighborsLoaded(sectionx.x, sectionx.z);
               if (!sectionx.built && sectionx.builtEarly) {
                  this.statBuiltEarly++;
               }

               int version = sectionx.queuedVersion;
               SectionSnapshot snapshot = SectionSnapshot.capture(this.level, sectionx.x, sectionx.y, sectionx.z, cache);
               this.inFlight.incrementAndGet();
               this.executor.execute(new Job(edited, () -> this.build(sectionx, version, snapshot, camera, edited)));
               scheduled++;
            }
         }

         this.statBuildsQueued = scheduled;
      }
   }

   /** Whether any of it is near enough to show through the fog at the edge of the view. */
   private static boolean insideFog(ThoriumSection section, Vec3 camera, int renderDistance) {
      double dx = Math.max(0.0, Math.abs(section.minBlockX() + 8 - camera.x) - 8.0);
      double dz = Math.max(0.0, Math.abs(section.minBlockZ() + 8 - camera.z) - 8.0);
      double end = renderDistance * 16.0;
      return dx * dx + dz * dz < end * end;
   }

   private boolean isAirOnly(ThoriumSection section) {
      LevelChunk chunk = this.level.getChunkSource().getChunk(section.x, section.z, ChunkStatus.FULL, false);
      if (chunk == null) {
         return false;
      } else {
         LevelChunkSection[] chunkSections = chunk.getSections();
         int index = this.level.getSectionIndexFromSectionY(section.y);
         return index >= 0 && index < chunkSections.length && chunkSections[index].hasOnlyAir();
      }
   }

   private static int distanceSqr(ThoriumSection s, int x, int y, int z) {
      int dx = s.x - x;
      int dy = s.y - y;
      int dz = s.z - z;
      return dx * dx + dy * dy + dz * dz;
   }

   private void build(ThoriumSection section, int version, SectionSnapshot snapshot, Vec3 camera, boolean edited) {
      ConcurrentLinkedQueue<SectionManager.BuildResult> results = edited ? this.edited : this.results;
      try {
         if (!this.closed) {
            long start = System.nanoTime();
            ThoriumMesh mesh = this.mesher.build(snapshot, this.meshCache, section.key, section.lodWanted);
            int translucent = mesh.freeQuads(2);
            if (translucent > 0) {
               mesh.translucentOrder = sortTranslucent(
                  mesh.translucentCentroids,
                  translucent,
                  (float)(camera.x - section.minBlockX()),
                  (float)(camera.y - section.minBlockY()),
                  (float)(camera.z - section.minBlockZ())
               );
               mesh.sortX = camera.x;
               mesh.sortY = camera.y;
               mesh.sortZ = camera.z;
            }

            this.statMeshNanosTotal = this.statMeshNanosTotal + (System.nanoTime() - start);
            this.statQuadsTotal = this.statQuadsTotal + (mesh.gridQuads(0) + mesh.gridQuads(1) + mesh.freeQuads(0) + mesh.freeQuads(1) + mesh.freeQuads(2));
            this.statBuiltTotal++;
            this.statMergeInput = this.statMergeInput + mesh.mergeInput;
            this.statMergeOutput = this.statMergeOutput + mesh.mergeOutput;
            results.add(new SectionManager.BuildResult(section, version, mesh));
            return;
         }
      } catch (Throwable var12) {
         if (!this.failedOnce) {
            this.failedOnce = true;
            Thorium.LOGGER.error("Thorium failed to build section {} {} {}", new Object[]{section.x, section.y, section.z, var12});
         }

         ThoriumMesh empty = new ThoriumMesh();

         for (int l = 0; l < 2; l++) {
            empty.grid[l] = new int[0];
         }

         for (int l = 0; l < 3; l++) {
            empty.free[l] = new int[0];
         }

         empty.visibility = 68719476735L;
         results.add(new SectionManager.BuildResult(section, version, empty));
      }
   }

   private void scheduleSorts(Vec3 camera, Collection<ThoriumSection> visible) {
      int budget = 8;

      for (ThoriumSection section : visible) {
         if (budget <= 0) {
            break;
         }

         int quads = section.freeQuads[2];
         if (quads != 0 && !section.sortQueued && !section.flatTranslucent && section.translucentCentroids != null) {
            double cx = section.minBlockX() + 8.0 - camera.x;
            double cy = section.minBlockY() + 8.0 - camera.y;
            double cz = section.minBlockZ() + 8.0 - camera.z;
            double distance = cx * cx + cy * cy + cz * cz;
            double moved = Double.isNaN(section.sortX) ? Double.POSITIVE_INFINITY : camera.distanceToSqr(section.sortX, section.sortY, section.sortZ);
            if (!(moved < (distance < 576.0 ? 1.0 : distance < NEAR_SORT_DISTANCE_SQR ? 16.0 : 64.0))) {
               section.sortX = camera.x;
               section.sortY = camera.y;
               section.sortZ = camera.z;
               section.sortQueued = true;
               budget--;
               float[] centroids = section.translucentCentroids;
               float relX = (float)(camera.x - section.minBlockX());
               float relY = (float)(camera.y - section.minBlockY());
               float relZ = (float)(camera.z - section.minBlockZ());
               this.executor.execute(new Job(true, () -> this.sortResults.add(new SectionManager.SortResult(section, sortTranslucent(centroids, quads, relX, relY, relZ)))));
            }
         }
      }
   }

   public static int[] sortTranslucent(float[] centroids, int quads, float relX, float relY, float relZ) {
      float[] distances = new float[quads];

      for (int i = 0; i < quads; i++) {
         float dx = centroids[i * 3] - relX;
         float dy = centroids[i * 3 + 1] - relY;
         float dz = centroids[i * 3 + 2] - relZ;
         distances[i] = dx * dx + dy * dy + dz * dz;
      }

      return RadixSort.sortDescending(distances, quads);
   }

   public void close() {
      this.closed = true;
      this.executor.shutdownNow();

      try {
         this.executor.awaitTermination(2L, TimeUnit.SECONDS);
      } catch (InterruptedException var3) {
         Thread.currentThread().interrupt();
      }

      this.meshCache.clear();
      if (this.nativeGraph != null) {
         this.nativeGraph.close();
      }

      ObjectIterator e = this.sections.values().iterator();

      while (e.hasNext()) {
         ThoriumSection section = (ThoriumSection)e.next();
         this.storage.release(section);
      }

      this.sections.clear();
   }

   /** Work for the builder threads: the player's changes and re-sorts first, then in the order given. */
   private static final class Job implements Runnable, Comparable<Job> {
      private static final AtomicLong COUNT = new AtomicLong();
      private final boolean first;
      private final long number = COUNT.getAndIncrement();
      private final Runnable work;

      Job(boolean first, Runnable work) {
         this.first = first;
         this.work = work;
      }

      @Override
      public void run() {
         this.work.run();
      }

      @Override
      public int compareTo(Job other) {
         return this.first != other.first ? (this.first ? -1 : 1) : Long.compare(this.number, other.number);
      }
   }

   private record BuildResult(ThoriumSection section, int version, ThoriumMesh mesh) {
   }

   private record SortResult(ThoriumSection section, int[] order) {
   }

   public static final class Standalone {
      private final Long2ObjectOpenHashMap<ThoriumSection> map = new Long2ObjectOpenHashMap();

      public ThoriumSection add(int x, int y, int z) {
         ThoriumSection section = new ThoriumSection(x, y, z);
         this.map.put(section.key, section);

         for (int d = 0; d < 6; d++) {
            ThoriumSection n = (ThoriumSection)this.map.get(SectionPos.asLong(x + Dir.DX[d], y + Dir.DY[d], z + Dir.DZ[d]));
            section.neighbors[d] = n;
            if (n != null) {
               n.neighbors[d ^ 1] = section;
            }
         }

         return section;
      }

      public ThoriumSection get(int x, int y, int z) {
         return (ThoriumSection)this.map.get(SectionPos.asLong(x, y, z));
      }
   }
}
