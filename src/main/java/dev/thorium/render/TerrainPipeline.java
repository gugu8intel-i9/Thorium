package dev.thorium.render;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.thorium.gpu.GlIds;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.gpu.Gpu;
import dev.thorium.mesh.GreedyMerger;
import dev.thorium.misc.GpuProfiler;
import dev.thorium.misc.PartCosts;
import dev.thorium.world.ThoriumSection;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryUtil;

public final class TerrainPipeline {
   private static final int CMD_INTS = 5;
   private static final int MAX_QUADS_PER_DRAW = 65536;
   private static final int I_TRANSLUCENT = 0;
   private static final int I_TIER = 1;
   private static final int I_GPU_FRAME = 2;
   private static final int I_COLOR = 3;
   private static final int I_DEPTH = 4;
   private static final int I_WIDTH = 5;
   private static final int I_HEIGHT = 6;
   private static final int I_FOG = 7;
   private static final int I_PROJECTION = 10;
   private static final int I_ATLAS = 13;
   private static final int I_ATLAS_W = 14;
   private static final int I_ATLAS_H = 15;
   private static final int I_LIGHTMAP = 16;
   private static final int I_MATERIALS = 17;
   private static final int I_FAST = 18;
   private static final int I_RGSS = 19;
   private static final int I_ANISOTROPY = 20;
   private static final int I_SAMPLE_MODE = 21;
   private static final int I_DUMMY_ATTRIBUTE = 22;
   private static final int I_INDEX_BUFFER = 23;
   private static final int I_SECTION_DATA = 24;
   private static final int I_FACE_CULLING = 25;
   private static final int I_ZERO_TO_ONE = 26;
   private static final int I_CAMERA_BLOCK = 27;
   private static final int I_TIME = 30;
   private static final int I_QUAD_TEX = 31;
   private static final int I_PAGE_TEX = 36;
   private static final int I_RANGE_START = 41;
   private static final int I_RANGE_COUNT = 46;
   private static final int I_SEGMENT_FIRST = 51;
   private static final int I_SEGMENT_COUNT = 56;
   private static final int I_FLAT = 61;
   private static final int I_UNIT_FACES = 62;
   private static final int I_ATTRIBUTES = 63;
   private static final int I_VERTEX_BUFFER = 64;
   private static final int I_PIECE_QUADS = 69;
   private static final int I_SKY = 70;
   private static final int INTS = 72;
   private int waterMask;
   private static final int F_VIEW = 0;
   private static final int F_CAMERA_FRAC = 16;
   private static final int F_FADE = 19;
   private static final int FLOATS = 20;
   private final TerrainStorage storage;
   private final Gpu gpu = Gpu.require();
   private final MemorySegment ints = Gpu.ints(INTS);
   /** Mesa's llvmpipe and the like: the drawing runs on the processor. */
   private final boolean softwareRenderer;
   private boolean sizeLogged;
   private final MemorySegment floats = Gpu.floats(20);
   private MemorySegment segmentMemory = Gpu.ints(256);
   private IntBuffer commands = MemoryUtil.memAllocInt(327680);
   private final float[] matrix = new float[16];
   private int[] candidateSlots = new int[4096];
   private final int[] rangeStart = new int[5];
   private final int[] rangeCount = new int[5];
   private ThoriumSection[] drawable = new ThoriumSection[4096];
   private long[] pendingRanges = new long[1024];
   private int rangeCountPending;
   private boolean prepared;
   private final Matrix4f view = new Matrix4f();
   private final Matrix4f combined = new Matrix4f();
   private final Matrix4f cameraProjection = new Matrix4f();
   private final boolean gpuCulling;
   private boolean gpuFrame;
   private final TerrainPipeline.Tier tier;
   private Vec3 camera = Vec3.ZERO;
   private TerrainVariant variant = TerrainVariant.DEFAULT;
   private int[] segmentEnds = new int[256];
   private int segmentCount;
   private final int[] segmentFirst = new int[5];
   private final int[] segmentsOfKind = new int[5];
   private ThoriumSection[] regionOrdered = new ThoriumSection[4096];
   private int[] regionBounds = new int[256];
   private int regionCount;
   private final Long2IntOpenHashMap regionRank = new Long2IntOpenHashMap();
   private int[] regionOfSection = new int[4096];
   private int[] regionFill = new int[256];
   public int statDraws;
   public long drawNanos;
   public long statQuads;
   public final long[] statKindQuads = new long[5];
   public int statDrawsBeforeMerge;
   public long statTranslucentMissing;
   public int statGroupsSkipped;
   private int currentKind;

   public TerrainPipeline(TerrainStorage storage) {
      this.storage = storage;
      if (!this.gpu.terrainCreate()) {
         throw new IllegalStateException(this.gpu.lastError());
      } else {
         String renderer = this.gpu.renderer().toLowerCase(Locale.ROOT);
         this.softwareRenderer = renderer.contains("llvmpipe") || renderer.contains("softpipe") || renderer.contains("software");
         GLCapabilities caps = GL.getCapabilities();
         TerrainPipeline.Tier indirect = !caps.OpenGL43 && !caps.GL_ARB_multi_draw_indirect ? TerrainPipeline.Tier.C : TerrainPipeline.Tier.B;
         TerrainPipeline.Tier best = !caps.OpenGL43 || !caps.OpenGL46 && !caps.GL_ARB_indirect_parameters ? indirect : TerrainPipeline.Tier.A;
         TerrainPipeline.Tier forced = forcedTier();
         TerrainPipeline.Tier chosen = forced != null && forced.compareTo(best) >= 0 ? forced : best;
         boolean culling = false;
         if (chosen == TerrainPipeline.Tier.A) {
            culling = this.gpu.terrainCreateCulling();
            if (culling) {
               Thorium.LOGGER.info("Thorium GPU culling active: two-pass Hi-Z occlusion, compute-generated draws");
            } else {
               Thorium.LOGGER.error("GPU culling unavailable, culling on the CPU: {}", this.gpu.lastError());
               chosen = indirect;
            }
         }

         this.gpuCulling = culling;
         this.tier = chosen;
         if (chosen == TerrainPipeline.Tier.C) {
            this.storage.enableVertexMirror();
         }

         GreedyMerger.setMergeFaces(this.variant.mergeFor(chosen));

         Thorium.LOGGER.info("Thorium terrain draw tier {} ({})", chosen, switch (chosen) {
            case A -> "GPU culling, compute-generated draws";
            case B -> "CPU culling, indirect multi-draw";
            case C -> "CPU culling, multi-draw with base vertex (OpenGL 3.3 / macOS path)";
         });
      }
   }

   private static TerrainPipeline.Tier forcedTier() {
      String value = System.getProperty("thorium.forceTier", ThoriumConfig.get().forceTier);
      if (value != null && !value.isBlank()) {
         try {
            return TerrainPipeline.Tier.valueOf(value.trim().toUpperCase(Locale.ROOT));
         } catch (IllegalArgumentException var2) {
            Thorium.LOGGER.warn("Unknown thorium.forceTier '{}', ignoring", value);
            return null;
         }
      } else {
         return null;
      }
   }

   public TerrainPipeline.Tier tier() {
      return this.tier;
   }

   public TerrainVariant variant() {
      return this.variant;
   }

   public boolean setVariant(TerrainVariant variant) {
      this.variant = variant;
      boolean merge = variant.mergeFor(this.tier);
      if (merge == GreedyMerger.mergeFaces()) {
         return false;
      } else {
         GreedyMerger.setMergeFaces(merge);
         return true;
      }
   }

   public boolean gpuCullingActive() {
      return this.gpuCulling && this.tier == TerrainPipeline.Tier.A && ThoriumConfig.get().gpuCulling;
   }

   private void putCommand(int count, int firstIndex, long baseVertex) {
      if (this.commands.remaining() < 5) {
         IntBuffer bigger = MemoryUtil.memAllocInt(this.commands.capacity() * 2);
         this.commands.flip();
         bigger.put(this.commands);
         MemoryUtil.memFree(this.commands);
         this.commands = bigger;
      }

      this.commands.put(count).put(1).put(firstIndex).put((int)baseVertex).put(0);
   }

   private void addRange(long start, long end) {
      this.statDrawsBeforeMerge++;
      if (this.rangeCountPending == this.pendingRanges.length) {
         this.pendingRanges = Arrays.copyOf(this.pendingRanges, this.pendingRanges.length * 2);
      }

      this.pendingRanges[this.rangeCountPending++] = start << 32 | end;
   }

   static int mergeRanges(long[] ranges, int count) {
      return mergeRanges(ranges, count, 0L);
   }

   static int mergeRanges(long[] ranges, int count, long maxGap) {
      Arrays.sort(ranges, 0, count);
      int out = 0;

      for (int i = 0; i < count; i++) {
         long start = ranges[i] >>> 32;
         long end = ranges[i] & 4294967295L;
         if (out > 0 && start <= (ranges[out - 1] & 4294967295L) + maxGap) {
            long prevStart = ranges[out - 1] >>> 32;
            long prevEnd = Math.max(ranges[out - 1] & 4294967295L, end);
            ranges[out - 1] = prevStart << 32 | prevEnd;
         } else {
            ranges[out++] = start << 32 | end;
         }
      }

      return out;
   }

   private void flushRanges() {
      // Tier C draws each kind with one index list built from these ranges, so bridging gaps only adds hidden quads;
      // unmerged ranges also keep the near-to-far order.
      int gap = this.tier == TerrainPipeline.Tier.C ? -1 : (this.variant.flatFor(this.tier) ? 0 : this.variant.mergeGap());
      int merged = gap < 0 ? this.rangeCountPending : mergeRanges(this.pendingRanges, this.rangeCountPending, this.currentKind <= 1 ? gap : gap / 2);

      for (int i = 0; i < merged; i++) {
         long start = this.pendingRanges[i] >>> 32;
         long end = this.pendingRanges[i] & 4294967295L;

         while (start < end) {
            long take = Math.min(65536L, end - start);
            this.putCommand((int)(take * 6L), 0, start * 4L);
            start += take;
         }
      }

      this.rangeCountPending = 0;
   }

   private void endSegment() {
      int end = this.commands.position() / 5;
      int previous = this.segmentsOfKind[this.currentKind] == 0 ? this.rangeStart[this.currentKind] : this.segmentEnds[this.segmentCount - 1];
      if (end != previous) {
         if (this.segmentCount == this.segmentEnds.length) {
            this.segmentEnds = Arrays.copyOf(this.segmentEnds, this.segmentCount * 2);
         }

         this.segmentEnds[this.segmentCount++] = end;
         this.segmentsOfKind[this.currentKind]++;
      }
   }

   private int groupRegions(int count) {
      if (this.regionOrdered.length < count) {
         this.regionOrdered = new ThoriumSection[count * 2];
         this.regionOfSection = new int[count * 2];
      }

      this.regionRank.clear();
      this.regionRank.defaultReturnValue(-1);
      int regions = 0;

      for (int n = 0; n < count; n++) {
         ThoriumSection s = this.drawable[n];
         long key = regionKey(s.minBlockX() >> 4, s.minBlockY() >> 4, s.minBlockZ() >> 4);
         int rank = this.regionRank.get(key);
         if (rank < 0) {
            rank = regions++;
            this.regionRank.put(key, rank);
         }

         this.regionOfSection[n] = rank;
      }

      if (this.regionBounds.length < regions + 1) {
         this.regionBounds = new int[(regions + 1) * 2];
         this.regionFill = new int[(regions + 1) * 2];
      }

      Arrays.fill(this.regionBounds, 0, regions + 1, 0);

      for (int n = 0; n < count; n++) {
         this.regionBounds[this.regionOfSection[n] + 1]++;
      }

      for (int r = 0; r < regions; r++) {
         this.regionBounds[r + 1] = this.regionBounds[r + 1] + this.regionBounds[r];
      }

      System.arraycopy(this.regionBounds, 0, this.regionFill, 0, regions);

      for (int n = 0; n < count; n++) {
         this.regionOrdered[this.regionFill[this.regionOfSection[n]]++] = this.drawable[n];
      }

      return regions;
   }

   static long regionKey(int sx, int sy, int sz) {
      return (sx >> 3 & 2097151L) << 42 | (sy >> 2 & 2097151L) << 21 | sz >> 3 & 2097151L;
   }

   public void prepare(List<ThoriumSection> visible, Vec3 camera, Matrix4fc viewRotation, Matrix4f viewProjection, Predicate<ThoriumSection> occluded) {
      this.camera = camera;
      this.view.set(viewRotation);
      // viewProjection = projection * viewRotation, so the projection is viewProjection * inverse(viewRotation).
      this.cameraProjection.set(viewProjection).mul(new Matrix4f(viewRotation).invert());
      this.commands.clear();
      this.statGroupsSkipped = 0;
      this.statDrawsBeforeMerge = 0;
      Arrays.fill(this.rangeCount, 0);
      this.gpuFrame = this.gpuCullingActive();
      if (this.gpuFrame) {
         this.prepareCandidates(visible, camera, viewProjection);
         occluded = section -> false;
      }

      if (this.drawable.length < visible.size()) {
         this.drawable = new ThoriumSection[visible.size() * 2];
      }

      int count = 0;
      SpriteAnimation.nextFrame();

      for (ThoriumSection section : visible) {
         if (section.hasGeometry() && !occluded.test(section) && !this.lostInFog(section, camera)) {
            this.drawable[count++] = section;
            SpriteAnimation.see(section.animated);
         }
      }

      boolean faceCulling = ThoriumConfig.get().faceCulling;
      // Small plants (grass, flowers) are skipped past this distance; they cost a lot to draw and are barely visible far away.
      int detail = ThoriumConfig.get().detailDistance;
      double detailSq = detail <= 0 ? Double.MAX_VALUE : (double)(detail + 8) * (detail + 8);
      this.segmentCount = 0;
      Arrays.fill(this.segmentsOfKind, 0);
      if (!this.gpuFrame) {
         boolean regions = this.variant.regions();
         boolean together = this.storage.cutoutTogether();
         ThoriumSection[] order = this.drawable;
         if (regions) {
            this.regionCount = this.groupRegions(count);
            order = this.regionOrdered;
         } else {
            this.regionCount = 1;
            this.regionBounds[0] = 0;
            this.regionBounds[1] = count;
         }

         for (int layer = 0; layer < 2; layer++) {
            int kind = layer == 0 ? 0 : 1;
            this.beginKind(kind);

            for (int r = 0; r < this.regionCount; r++) {
               for (int n = this.regionBounds[r]; n < this.regionBounds[r + 1]; n++) {
                  this.gridRanges(order[n], layer, kind, faceCulling);
                  ThoriumSection s = order[n];
                  if (layer == 1 && together && s.freeQuads[1] > 0 && s.kindOffset[3] >= 0L && distanceSq(s, camera) <= detailSq) {
                     // Tier C: free cutout quads sit in the grid cutout arena (TerrainStorage.cutoutTogether).
                     this.addRange(s.kindOffset[3], s.kindOffset[3] + s.kindUnits[3] / 2L);
                  }
               }

               this.flushRanges();
               this.endSegment();
            }

            this.endKind(kind);
         }

         for (int layer = 0; layer < 2; layer++) {
            int kind = layer == 0 ? 2 : 3;
            this.beginKind(kind);

            for (int r = 0; r < this.regionCount; r++) {
               for (int n = this.regionBounds[r]; n < this.regionBounds[r + 1]; n++) {
                  ThoriumSection s = order[n];
                  int quads = s.freeQuads[layer];
                  if (quads > 0 && !(layer == 1 && (together || distanceSq(s, camera) > detailSq))) {
                     long start = s.kindOffset[kind] / 2L;
                     this.addRange(start, start + s.kindDataUnits[kind] / 2L);
                  }
               }

               this.flushRanges();
               this.endSegment();
            }

            this.endKind(kind);
         }
      }

      this.rangeStart[4] = this.commands.position() / 5;

      for (int nx = count - 1; nx >= 0; nx--) {
         ThoriumSection s = this.drawable[nx];
         if (s.freeQuads[2] > 0 && s.indexOffset < 0L) {
            this.statTranslucentMissing++;
         }

         if (s.freeQuads[2] > 0 && s.indexOffset >= 0L) {
            this.putCommand(s.indexCount, (int)s.indexOffset, s.kindOffset[4] * 2L);
            this.statDrawsBeforeMerge++;
         }
      }

      this.rangeCount[4] = this.commands.position() / 5 - this.rangeStart[4];
      this.commands.flip();
      this.statDraws = this.commands.remaining() / 5;
      long quads = 0L;

      for (int kind = 0; kind < 5; kind++) {
         long k = 0L;
         for (int i = this.rangeStart[kind]; i < this.rangeStart[kind] + this.rangeCount[kind]; i++) {
            k += this.commands.get(i * 5) / 6;
         }
         this.statKindQuads[kind] = k;
         if (kind < 4) {
            quads += k;
         }
      }

      this.statQuads = quads;
      this.prepared = true;
      if (this.tier != TerrainPipeline.Tier.C) {
         this.gpu.terrainUploadCommands(MemoryUtil.memAddress(this.commands), this.commands.remaining());
      }
   }

   private void prepareCandidates(List<ThoriumSection> visible, Vec3 camera, Matrix4f viewProjection) {
      if (this.candidateSlots.length < visible.size()) {
         this.candidateSlots = new int[visible.size() * 2];
      }

      int count = 0;

      for (ThoriumSection section : visible) {
         if (section.hasGeometry() && section.slot >= 0) {
            this.candidateSlots[count++] = section.slot;
         }
      }

      viewProjection.get(this.matrix);
      this.gpu.terrainCullingPrepare(this.candidateSlots, count, this.storage.slotCapacity(), this.matrix, new double[]{camera.x, camera.y, camera.z});
   }

   private void beginKind(int kind) {
      this.currentKind = kind;
      this.rangeStart[kind] = this.commands.position() / 5;
      this.rangeCountPending = 0;
      this.segmentFirst[kind] = this.segmentCount;
   }

   private void endKind(int kind) {
      this.flushRanges();
      this.endSegment();
      this.rangeCount[kind] = this.commands.position() / 5 - this.rangeStart[kind];
   }

   private void gridRanges(ThoriumSection s, int layer, int kind, boolean faceCulling) {
      long start = s.kindOffset[kind];
      if (start >= 0L) {
         long dataEnd = start + s.kindDataUnits[kind];
         // The page tail holds hidden quads: worth drawing only where it joins two draws into one.
         long allocEnd = this.tier == TerrainPipeline.Tier.C ? dataEnd : start + s.kindUnits[kind];
         int[] counts = s.gridGroupCounts[layer];
         long mask = faceCulling ? s.cullMask : 281474976710655L;
         long cursor = start;
         long runFrom = -1L;

         for (int g = 0; g < 48; g++) {
            int c = counts[g];
            if (c != 0) {
               if ((mask & 1L << g) != 0L) {
                  if (runFrom < 0L) {
                     runFrom = cursor;
                  }
               } else {
                  this.statGroupsSkipped++;
                  if (runFrom >= 0L) {
                     this.addRange(runFrom, cursor);
                     runFrom = -1L;
                  }
               }

               cursor += c;
            }
         }

         if (runFrom >= 0L) {
            this.addRange(runFrom, cursor == dataEnd ? allocEnd : cursor);
         }
      }
   }

   private float fogEdge = Float.MAX_VALUE;
   private float fogEnvironment = Float.MAX_VALUE;

   /** Where fog is complete. Past it a pixel is exactly the sky behind it, so nothing there needs drawing. */
   public void setFogEnds(float edge, float environment) {
      this.fogEdge = edge;
      this.fogEnvironment = environment;
   }

   private boolean lostInFog(ThoriumSection s, Vec3 camera) {
      double x = Math.max(Math.max(s.minBlockX() - camera.x, camera.x - s.minBlockX() - 16), 0.0);
      double y = Math.max(Math.max(s.minBlockY() - camera.y, camera.y - s.minBlockY() - 16), 0.0);
      double z = Math.max(Math.max(s.minBlockZ() - camera.z, camera.z - s.minBlockZ() - 16), 0.0);
      double flat = Math.sqrt(x * x + z * z);
      return Math.max(flat, y) > this.fogEdge || Math.sqrt(flat * flat + y * y) > this.fogEnvironment;
   }

   static double distanceSq(ThoriumSection s, Vec3 camera) {
      double x = camera.x - (s.minBlockX() + 8);
      double y = camera.y - (s.minBlockY() + 8);
      double z = camera.z - (s.minBlockZ() + 8);
      return x * x + y * y + z * z;
   }

   static int visibleFaces(ThoriumSection s, Vec3 camera) {
      double x = camera.x - s.minBlockX();
      double y = camera.y - s.minBlockY();
      double z = camera.z - s.minBlockZ();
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

   public void endFrame() {
      this.prepared = false;
   }

   private static final String DEBUG_SKIP = System.getProperty("thorium.debugSkip", "");

   /** GL name of the depths water must stay behind (inside boats), or 0 without any. */
   public void setWaterMask(int texture) {
      this.waterMask = texture;
   }

   public boolean render(GpuTexture colorTexture, GpuTexture depthTexture, int width, int height, int sky, boolean translucent) {
      if (PartCosts.skips(translucent ? PartCosts.Part.WATER : PartCosts.Part.LAND)) {
         return this.prepared;
      }

      if (!DEBUG_SKIP.isEmpty() && (DEBUG_SKIP.equals("all") || DEBUG_SKIP.equals(translucent ? "translucent" : "opaque"))) {
         return this.prepared;
      }
      if (!this.sizeLogged) {
         this.sizeLogged = true;
         Thorium.LOGGER.info("Thorium draws terrain into a {}x{} target", width, height);
      }
      int color = GlIds.texture(colorTexture);
      int depth = GlIds.texture(depthTexture);
      if (this.prepared && color > 0 && depth > 0) {
         Minecraft var19 = Minecraft.getInstance();
         GpuBufferSlice fog = RenderSystem.getShaderFog();
         GpuBufferSlice projection = RenderSystem.getProjectionMatrixBuffer();
         if (fog != null && projection != null) {
            GpuProfiler.mark(translucent ? 3 : 1);
            MemorySegment p = this.ints;
            MemorySegment f = this.floats;
            set(p, 0, translucent ? 1 : 0);
            set(p, 1, this.tier.ordinal());
            set(p, 2, this.gpuFrame ? 1 : 0);
            set(p, 3, color);
            set(p, 4, depth);
            set(p, 5, width);
            set(p, 6, height);
            set(p, 7, GlIds.buffer(fog.buffer()));
            set(p, 8, (int)fog.offset());
            set(p, 9, (int)fog.length());
            set(p, 10, GlIds.buffer(projection.buffer()));
            set(p, 11, (int)projection.offset());
            set(p, 12, (int)projection.length());
            GpuTexture atlas = var19.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).textureView().texture();
            set(p, 13, GlIds.texture(atlas));
            set(p, 14, atlas.getWidth(0));
            set(p, 15, atlas.getHeight(0));
            set(p, 16, GlIds.texture(var19.gameRenderer.lightmap().texture()));
            set(p, 17, this.storage.materials.texture());
            boolean rgss = var19.options.textureFiltering().get() == TextureFilteringMethod.RGSS && !PartCosts.skips(PartCosts.Part.SMOOTH_TEXTURES);
            set(p, 18, ThoriumConfig.get().fastTextureFiltering && !rgss ? (this.variant.sampling() == 3 ? 2 : 1) : 0);
            set(p, 19, rgss ? 1 : 0);
            set(
               p,
               20,
               var19.options.textureFiltering().get() == TextureFilteringMethod.ANISOTROPIC && this.variant.sampling() == 0
                  ? var19.options.maxAnisotropyValue()
                  : 1
            );
            set(p, 21, this.variant.sampling() == 2 ? 1 : 0);
            set(p, 22, this.variant.dummyAttribute() ? 1 : 0);
            set(p, 61, this.variant.flatFor(this.tier) ? 1 : 0);
            set(p, 62, GreedyMerger.mergeFaces() || ThoriumConfig.get().lodDistance > 0 ? 0 : 1);
            boolean pieces = this.tier == TerrainPipeline.Tier.C && this.variant.piecesFor(this.softwareRenderer);
            set(p, 69, pieces ? 4096 : 0);
            set(p, 70, sky);
            set(p, 71, translucent ? this.waterMask : 0);
            GpuProfiler.flushBetweenParts = pieces;
            GpuArena[] vertices = this.storage.vertices;
            set(p, 63, vertices != null ? 1 : 0);

            for (int kind = 0; kind < 5; kind++) {
               set(p, 64 + kind, vertices != null ? vertices[kind].buffer() : 0);
            }

            set(p, 23, this.storage.indices.buffer());
            set(p, 24, 0);
            set(p, 25, ThoriumConfig.get().faceCulling ? 1 : 0);
            set(p, 26, RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1 : 0);
            int bx = (int)Math.floor(this.camera.x);
            int by = (int)Math.floor(this.camera.y);
            int bz = (int)Math.floor(this.camera.z);
            set(p, 27, bx);
            set(p, 28, by);
            set(p, 29, bz);
            set(p, 30, (int)Util.getMillis());

            for (int kind = 0; kind < 5; kind++) {
               set(p, 31 + kind, this.storage.quads[kind].texture());
               set(p, 36 + kind, this.storage.pages[kind].texture());
               set(p, 41 + kind, this.rangeStart[kind]);
               set(p, 46 + kind, this.rangeCount[kind]);
               set(p, 51 + kind, this.segmentFirst[kind]);
               set(p, 56 + kind, this.segmentsOfKind[kind]);
            }

            // One combined matrix per corner: Minecraft's projection as it wrote it this frame (bobbing included),
            // or the camera's when that copy is missing.
            Matrix4f captured = ProjectionCapture.get(projection.buffer());
            this.combined.set(captured != null ? captured : this.cameraProjection).mul(this.view);
            this.combined.get(this.matrix);
            MemorySegment.copy(this.matrix, 0, f, ValueLayout.JAVA_FLOAT, 0L, 16);
            f.setAtIndex(ValueLayout.JAVA_FLOAT, 16L, (float)(this.camera.x - bx));
            f.setAtIndex(ValueLayout.JAVA_FLOAT, 17L, (float)(this.camera.y - by));
            f.setAtIndex(ValueLayout.JAVA_FLOAT, 18L, (float)(this.camera.z - bz));
            f.setAtIndex(ValueLayout.JAVA_FLOAT, 19L, (float)((Double)var19.options.chunkSectionFadeInTime().get() * 1000.0));
            if (this.segmentMemory.byteSize() < this.segmentCount * 4L) {
               this.segmentMemory = Gpu.ints(this.segmentCount * 2);
            }

            MemorySegment.copy(this.segmentEnds, 0, this.segmentMemory, ValueLayout.JAVA_INT, 0L, this.segmentCount);
            long drawStart = System.nanoTime();
            this.gpu.terrainRender(p, f, MemoryUtil.memAddress(this.commands), this.commands.limit(), this.segmentMemory, this.segmentCount);
            this.drawNanos = this.drawNanos + (System.nanoTime() - drawStart);
            GpuProfiler.mark(translucent ? 4 : 2);
            return true;
         } else {
            return true;
         }
      } else {
         return this.prepared;
      }
   }

   private static void set(MemorySegment block, int index, int value) {
      block.setAtIndex(ValueLayout.JAVA_INT, (long)index, value);
   }

   public void close() {
      this.gpu.terrainDestroy();
      MemoryUtil.memFree(this.commands);
   }

   public static enum Tier {
      A,
      B,
      C;
   }
}
