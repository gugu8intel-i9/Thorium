package dev.thorium.mesh;

import dev.thorium.nativebridge.NativeCore;
import dev.thorium.world.SectionSnapshot;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLongArray;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.BakedQuad.MaterialInfo;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

public final class ThoriumMesher {
   private static final float EPS = 1.0E-4F;
   private static final int INTERIOR = 131070;
   private static final Direction[] DIRECTIONS = Direction.values();
   private final BlockStateTable table;
   private final SpriteRegistry sprites;
   private final MaterialRegistry materials;
   private final BlockColors blockColors;
   private final FluidMesher fluidMesher;
   private final boolean ambientOcclusion;
   private final ThreadLocal<ThoriumMesher.Scratch> scratch = ThreadLocal.withInitial(ThoriumMesher.Scratch::new);
   public final AtomicLongArray stageNanos = new AtomicLongArray(5);
   private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
   private static final boolean TIMED = Boolean.getBoolean("thorium.logStats");

   public ThoriumMesher(
      BlockStateTable table,
      SpriteRegistry sprites,
      MaterialRegistry materials,
      BlockColors blockColors,
      FluidStateModelSet fluidModels,
      boolean ambientOcclusion
   ) {
      this.table = table;
      this.sprites = sprites;
      this.materials = materials;
      this.blockColors = blockColors;
      this.fluidMesher = new FluidMesher(fluidModels);
      this.ambientOcclusion = ambientOcclusion;
   }

   public BlockStateTable table() {
      return this.table;
   }

   SpriteRegistry sprites() {
      return this.sprites;
   }

   public ThoriumMesh build(SectionSnapshot snapshot) {
      return this.build(snapshot, null, 0L);
   }

   public ThoriumMesh build(SectionSnapshot snapshot, MeshCache cache, long key) {
      return this.build(snapshot, cache, key, false);
   }

   public ThoriumMesh build(SectionSnapshot snapshot, MeshCache cache, long key, boolean lod) {
      ThoriumMesher.Scratch s = this.scratch.get();
      s.reset();
      s.lod = lod;
      s.smartLeaves = Integer.getInteger("thorium.smartLeaves", dev.thorium.config.ThoriumConfig.get().smartLeaves ? 1 : 0);
      long t0 = cpuNanos();
      snapshot.expand();
      ThoriumMesh mesh = new ThoriumMesh();
      mesh.lod = lod;
      mesh.blockEntities = snapshot.blockEntities;
      long t1 = cpuNanos();
      boolean anyRenderable = this.classify(snapshot, s);
      long hash = 0L;
      if (cache != null) {
         hash = MeshCache.hash(s.ids, snapshot.light) ^ (lod ? 0x5DEECE66DL : 0L);
         ThoriumMesh cached = cache.get(key, hash);
         if (cached != null) {
            cached.blockEntities = snapshot.blockEntities;
            // The cache keeps geometry only. Without this a far chunk looks wrong-sized forever and rebuilds as you walk.
            cached.lod = lod;
            return cached;
         }
      }

      long t2 = cpuNanos();
      mesh.visibility = BitVisGraph.compute(s.freeRows);
      long t3 = cpuNanos();
      long t4 = t3;
      if (anyRenderable) {
         this.beginGather(snapshot, s);
         this.meshBlocks(snapshot, s);
         if (!s.animated.isEmpty()) {
            mesh.animated = s.animated.toArray(ThoriumMesh.NO_SPRITES);
         }
         t4 = cpuNanos();
         this.runKernel(snapshot, s);
      }

      long t5 = cpuNanos();
      this.stageNanos.addAndGet(0, t1 - t0);
      this.stageNanos.addAndGet(1, t2 - t1);
      this.stageNanos.addAndGet(2, t3 - t2);
      this.stageNanos.addAndGet(3, t4 - t3);
      this.stageNanos.addAndGet(4, t5 - t4);

      for (int l = 0; l < 2; l++) {
         int total = 0;

         for (int d = 0; d < 6; d++) {
            total += s.gridOut[l][d].size;
            mesh.gridDirCounts[l][d] = s.gridOut[l][d].size / 4;
         }

         int[] grid = new int[total];
         int offset = 0;

         for (int d = 0; d < 6; d++) {
            IntBuilder b = s.gridOut[l][d];
            MeshBounds.sortByOctant(b.data, b.size, grid, offset, mesh.gridGroupCounts[l], d);
            offset += b.size;
         }

         mesh.grid[l] = grid;
      }

      for (int l = 0; l < 3; l++) {
         mesh.free[l] = s.freeOut[l].toArray();
      }

      mesh.translucentCentroids = s.centroids.toArray();
      MeshBounds.compute(mesh);
      mesh.mergeInput = s.mergeInput;
      mesh.mergeOutput = s.mergeOutput;
      if (cache != null) {
         cache.put(key, hash, mesh);
      }

      return mesh;
   }

   private boolean classify(SectionSnapshot snapshot, ThoriumMesher.Scratch s) {
      Arrays.fill(s.occRows, 0);

      for (int d = 0; d < 6; d++) {
         Arrays.fill(s.fullRows[d], 0);
      }

      Arrays.fill(s.renderRows, 0);
      Arrays.fill(s.cullOnlyRows, 0);
      Arrays.fill(s.freeRows, 0);
      boolean anyRenderable = false;
      BlockState lastState = null;
      int lastId = 0;

      for (int py = 0; py < 18; py++) {
         for (int pz = 0; pz < 18; pz++) {
            int row = Grid.row(py, pz);
            int base = row * 18;
            boolean interiorRow = py >= 1 && py <= 16 && pz >= 1 && pz <= 16;

            for (int px = 0; px < 18; px++) {
               int i = base + px;
               BlockState state = snapshot.states[i];
               int id;
               if (state == lastState) {
                  id = lastId;
               } else {
                  id = BlockStateTable.id(state);
                  lastState = state;
                  lastId = id;
               }

               int f = this.table.flags(id);
               s.ids[i] = id;
               s.flags[i] = f;
               int bit = 1 << px;
               if ((f & 2) != 0) {
                  s.occRows[row] = s.occRows[row] | bit;
               }

               int faces = this.table.fullFaces(id);
               if (faces != 0) {
                  for (int d = 0; d < 6; d++) {
                     if ((faces & 1 << d) != 0) {
                        s.fullRows[d][row] = s.fullRows[d][row] | bit;
                     }
                  }
               }

               if (interiorRow && px >= 1 && px <= 16) {
                  if ((f & 12) != 0) {
                     s.renderRows[row] = s.renderRows[row] | bit;
                     anyRenderable = true;
                  }

                  if ((f & 16) != 0 && (f & 8) == 0) {
                     s.cullOnlyRows[row] = s.cullOnlyRows[row] | bit;
                  }

                  if ((f & 2) == 0) {
                     s.freeRows[(py - 1) * 16 + (pz - 1)] = s.freeRows[(py - 1) * 16 + (pz - 1)] | 1 << px - 1;
                  }
               }
            }
         }
      }

      return anyRenderable;
   }

   private void meshBlocks(SectionSnapshot snapshot, ThoriumMesher.Scratch s) {
      int ox = snapshot.originX();
      int oy = snapshot.originY();
      int oz = snapshot.originZ();

      for (int py = 1; py <= 16; py++) {
         for (int pz = 1; pz <= 16; pz++) {
            int row = Grid.row(py, pz);
            int candidates = s.renderRows[row] & 131070;
            if (candidates != 0) {
               int hiddenEast = s.fullRows[4][row] >>> 1;
               int hiddenWest = s.fullRows[5][row] << 1;
               int hiddenUp = s.fullRows[0][Grid.row(py + 1, pz)];
               int hiddenDown = s.fullRows[1][Grid.row(py - 1, pz)];
               int hiddenSouth = s.fullRows[2][Grid.row(py, pz + 1)];
               int hiddenNorth = s.fullRows[3][Grid.row(py, pz - 1)];
               int enclosed = hiddenEast & hiddenWest & hiddenUp & hiddenDown & hiddenSouth & hiddenNorth;
               candidates &= ~(enclosed & s.cullOnlyRows[row]);
               int[] hidden = s.hidden;
               hidden[0] = hiddenDown;
               hidden[1] = hiddenUp;
               hidden[2] = hiddenNorth;
               hidden[3] = hiddenSouth;
               hidden[4] = hiddenWest;
               hidden[5] = hiddenEast;

               while (candidates != 0) {
                  int px = Integer.numberOfTrailingZeros(candidates);
                  candidates &= candidates - 1;
                  int i = row * 18 + px;
                  BlockState state = snapshot.states[i];
                  int f = s.flags[i];
                  s.pos.set(ox + px - 1, oy + py - 1, oz + pz - 1);
                  if ((f & 4) != 0) {
                     int visible = 0;

                     for (int d = 0; d < 6; d++) {
                        if ((hidden[d] >>> px & 1) == 0) {
                           int n = Grid.index(px + Dir.DX[d], py + Dir.DY[d], pz + Dir.DZ[d]);
                           if (((s.flags[n] & 1) != 0 || this.shouldRenderFace(s, state, s.ids[i], snapshot.states[n], s.ids[n], d))
                              && !smartLeafHidden(snapshot, state, px, py, pz, d, s.lod ? 2 : s.smartLeaves)) {
                              visible |= 1 << d;
                           }
                        }
                     }

                     this.gatherModel(snapshot, s, state, s.ids[i], f, i, visible);
                  }

                  if ((f & 8) != 0) {
                     if (!s.fluidTableReady) {
                        this.fillFluidTable(snapshot, s);
                     }

                     this.fluidMesher.gather(this, snapshot, s, state, i, px, py, pz);
                     s.fluidCount++;
                     s.emitBound += 6;
                  }
               }
            }
         }
      }
   }

   /**
    * Smart leaves: a leaf face that looks into another leaf block is skipped when that block is itself backed by leaves
    * (mode 1), or always (mode 2). Tree tops keep their outside look while most hidden faces inside them go away.
    */
   private static boolean smartLeafHidden(SectionSnapshot snapshot, BlockState state, int px, int py, int pz, int d, int mode) {
      if (mode == 0 || !(state.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock)) {
         return false;
      }
      int nx = px + Dir.DX[d];
      int ny = py + Dir.DY[d];
      int nz = pz + Dir.DZ[d];
      if (!(snapshot.states[Grid.index(nx, ny, nz)].getBlock() instanceof net.minecraft.world.level.block.LeavesBlock)) {
         return false;
      }
      if (mode == 2) {
         return true;
      }
      int bx = nx + Dir.DX[d];
      int by = ny + Dir.DY[d];
      int bz = nz + Dir.DZ[d];
      if (bx < 0 || by < 0 || bz < 0 || bx >= 18 || by >= 18 || bz >= 18) {
         return false;
      }
      BlockState behind = snapshot.states[Grid.index(bx, by, bz)];
      return behind.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock || behind.canOcclude();
   }

   private boolean shouldRenderFace(ThoriumMesher.Scratch s, BlockState state, int id, BlockState neighbor, int neighborId, int dir) {
      long key = Long.MIN_VALUE | (long)id << 32 | (long)neighborId << 3 | dir;
      long h = key * -7046029254386353131L;
      int slot = (int)(h >>> 52);
      if (s.faceKeys[slot] == key) {
         return s.faceVisible[slot];
      } else {
         boolean visible = Block.shouldRenderFace(state, neighbor, DIRECTIONS[dir]);
         s.faceKeys[slot] = key;
         s.faceVisible[slot] = visible;
         return visible;
      }
   }

   private void beginGather(SectionSnapshot snapshot, ThoriumMesher.Scratch s) {
      s.fluids.clear();
      s.animated.clear();
      s.fluidCount = 0;
      s.fluidTableReady = false;
      s.cells.clear();
      s.quadData.clear();
      s.cellCount = 0;
      s.quadCount = 0;
      s.emitBound = 0;
      s.buildStamp++;
      CardinalLighting cardinal = snapshot.cardinalLighting();

      for (int d = 0; d < 6; d++) {
         s.shade[d] = cardinal.byFace(DIRECTIONS[d]);
      }
   }

   private void gatherModel(SectionSnapshot snapshot, ThoriumMesher.Scratch s, BlockState state, int id, int flags, int index, int visible) {
      BlockStateModel model = this.table.model(id);
      if (model != null) {
         s.random.setSeed(mixSeed(s.pos.getX(), s.pos.getY(), s.pos.getZ()));
         s.parts.clear();
         model.collectParts(s.random, s.parts);
         boolean emissive = state.getLightEmission() > 0;
         ThoriumMesher.Variant variant = this.variant(s, emissive);
         if (variant.quadCount != 0) {
            if (variant.stamp != s.buildStamp) {
               variant.stamp = s.buildStamp;
               s.animated.addAll(variant.animated);
               variant.first = s.quadCount;
               s.quadData.addAll(variant.quads, 0, variant.quadCount * 32);
               s.quadCount = s.quadCount + variant.quadCount;
            }

            Vec3 offset = state.getOffset(s.pos);
            IntBuilder c = s.cells;
            c.add(index);
            c.add(visible);
            c.add(variant.first);
            c.add(variant.quadCount);
            // Far chunks draw leaves solid: only their outer layer is kept, and holes in it would show the sky.
            c.add((flags & 32) != 0 || s.lod && state.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock ? 1 : 0);
            c.add(Float.floatToRawIntBits((float)offset.x));
            c.add(Float.floatToRawIntBits((float)offset.y));
            c.add(Float.floatToRawIntBits((float)offset.z));
            Arrays.fill(s.tintCache, 0);

            for (int slot = 0; slot < 8; slot++) {
               c.add(slot < variant.slots ? this.tint(snapshot, s, state, variant.slotTint[slot]) : -1);
            }

            s.cellCount++;
            s.emitBound = s.emitBound + variant.quadCount;
         }
      }
   }

   private ThoriumMesher.Variant variant(ThoriumMesher.Scratch s, boolean emissive) {
      List<BlockStateModelPart> parts = s.parts;
      if (parts.size() == 1) {
         Reference2ObjectOpenHashMap<BlockStateModelPart, ThoriumMesher.Variant> map = emissive ? s.singleEmissive : s.singleVariants;
         ThoriumMesher.Variant v = (ThoriumMesher.Variant)map.get(parts.get(0));
         if (v == null) {
            v = this.encode(s, parts, emissive);
            map.put(parts.get(0), v);
         }

         return v;
      } else {
         ThoriumMesher.PartsKey key = new ThoriumMesher.PartsKey(parts, emissive);
         ThoriumMesher.Variant v = s.multiVariants.get(key);
         if (v == null) {
            v = this.encode(s, parts, emissive);
            s.multiVariants.put(key, v);
         }

         return v;
      }
   }

   private ThoriumMesher.Variant encode(ThoriumMesher.Scratch s, List<BlockStateModelPart> parts, boolean emissive) {
      IntBuilder out = new IntBuilder();
      int[] slotTint = new int[8];
      int[] slots = new int[]{0};
      int count = 0;

      for (BlockStateModelPart part : parts) {
         boolean ao = this.ambientOcclusion && part.useAmbientOcclusion() && !emissive;

         for (int d = 0; d < 6; d++) {
            for (BakedQuad quad : part.getQuads(DIRECTIONS[d])) {
               this.encodeQuad(s, out, quad, d, ao, slotTint, slots);
               count++;
            }
         }

         for (BakedQuad quad : part.getQuads(null)) {
            this.encodeQuad(s, out, quad, 6, ao, slotTint, slots);
            count++;
         }
      }

      ThoriumMesher.Variant variant = new ThoriumMesher.Variant(out.toArray(), count, slotTint, slots[0]);
      for (BlockStateModelPart part : parts) {
         for (int d = 0; d <= 6; d++) {
            for (BakedQuad quad : part.getQuads(d < 6 ? DIRECTIONS[d] : null)) {
               s.noteAnimated(quad.materialInfo().sprite(), variant.animated);
            }
         }
      }
      return variant;
   }

   private void encodeQuad(ThoriumMesher.Scratch s, IntBuilder out, BakedQuad quad, int cull, boolean ao, int[] slotTint, int[] slots) {
      MaterialInfo material = quad.materialInfo();
      TextureAtlasSprite sprite = material.sprite();
      int dir = quad.direction().ordinal();
      int axis = Dir.axis(dir);

      for (int k = 0; k < 4; k++) {
         Vector3fc p = quad.position(k);
         s.vx[k] = p.x();
         s.vy[k] = p.y();
         s.vz[k] = p.z();
      }

      float plane = component(s, 0, axis);
      boolean aligned = true;

      for (int k = 1; k < 4; k++) {
         if (Math.abs(component(s, k, axis) - plane) > 1.0E-4F) {
            aligned = false;
            break;
         }
      }

      boolean tinted = material.isTinted() && material.tintIndex() >= 0;
      int slot = 0;
      if (tinted) {
         slot = -1;

         for (int i = 0; i < slots[0]; i++) {
            if (slotTint[i] == material.tintIndex()) {
               slot = i;
            }
         }

         if (slot < 0) {
            slot = Math.min(slots[0], 7);
            slotTint[slot] = material.tintIndex();
            slots[0] = Math.min(slots[0] + 1, 8);
         }
      }

      int flags = (aligned ? 1 : 0) | (ao ? 2 : 0) | (material.shadeDirectionOverride() != net.minecraft.core.Direction.UP ? 4 : 0) | (tinted ? 8 : 0);
      out.add(cull);
      out.add(dir);
      out.add(material.layer().ordinal());
      out.add(flags);
      out.add(slot);
      out.add(this.spriteId(s, sprite));
      out.add(this.gridTransform(s, quad, sprite, dir));
      out.add(material.lightEmission());
      out.add(Float.floatToRawIntBits(plane));

      for (int kx = 0; kx < 4; kx++) {
         out.add(Float.floatToRawIntBits(s.vx[kx]));
         out.add(Float.floatToRawIntBits(s.vy[kx]));
         out.add(Float.floatToRawIntBits(s.vz[kx]));
      }

      for (int kx = 0; kx < 4; kx++) {
         long uv = quad.packedUV(kx);
         out.add(Float.floatToRawIntBits(UVPair.unpackU(uv)));
         out.add(Float.floatToRawIntBits(UVPair.unpackV(uv)));
      }

      out.add(0);
      out.add(0);
      out.add(0);
   }

   private void fillFluidTable(SectionSnapshot snapshot, ThoriumMesher.Scratch s) {
      s.fluidTableReady = true;

      for (int i = 0; i < 5832; i++) {
         if ((s.flags[i] & 8) == 0) {
            s.fluidGroup[i] = 0;
         } else {
            FluidMesher.Info info = this.fluidMesher.info(this, s, snapshot.states[i].getFluidState());
            s.fluidGroup[i] = info.group;
            s.fluidHeight[i] = info.height;
         }
      }
   }

   int spriteIdCached(ThoriumMesher.Scratch s, TextureAtlasSprite sprite) {
      return this.spriteId(s, sprite);
   }

   private void runKernel(SectionSnapshot snapshot, ThoriumMesher.Scratch s) {
      if (s.cellCount != 0 || s.fluidCount != 0) {
         int bound = MeshKernel.outputBound(s.emitBound);
         if (s.kernelOut.length < bound) {
            s.kernelOut = new int[Math.max(bound, s.kernelOut.length * 2)];
         }

         int[] out = s.kernelOut;
         NativeCore core = NativeCore.get();
         int written = core == null
            ? -1
            : core.meshBlocks(
               s.cells.data,
               s.cellCount,
               s.quadData.data,
               s.quadCount,
               s.flags,
               snapshot.light,
               s.shade,
               s.fluids.data,
               s.fluidCount,
               s.fluidGroup,
               s.fluidHeight,
               out,
               s.lod
            );
         if (written < 0) {
            s.kernel
               .run(s.cells.data, s.cellCount, s.quadData.data, s.flags, snapshot.light, s.shade, s.fluids.data, s.fluidCount, s.fluidGroup, s.fluidHeight, out);
         }

         int gridInts = 0;

         for (int i = 0; i < 12; i++) {
            gridInts += out[i];
         }

         int freeInts = out[12] + out[13] + out[14];
         int palette = 20 + gridInts + freeInts + out[15];
         int pairs = out[16];
         if (s.paletteIds.length < pairs) {
            s.paletteIds = new int[pairs * 2];
         }

         for (int j = 0; j < pairs; j++) {
            int material = this.material(s, out[palette + j * 2], out[palette + j * 2 + 1]);
            s.paletteIds[j] = Math.max(material, 0);
         }

         int p = 20;

         for (int slot = 0; slot < 12; slot++) {
            IntBuilder grid = s.gridOut[slot / 6][slot % 6];

            for (int end = p + out[slot]; p < end; p += 4) {
               grid.add(out[p]);
               grid.add(s.paletteIds[out[p + 1] & 16777215] | out[p + 1] & 0xFF000000);
               grid.add(out[p + 2]);
               grid.add(out[p + 3]);
            }
         }

         for (int l = 0; l < 3; l++) {
            s.freeOut[l].addAll(out, p, out[12 + l]);
            p += out[12 + l];
         }

         for (int j = 0; j < out[15]; j++) {
            s.centroids.add(Float.intBitsToFloat(out[p++]));
         }

         s.mergeInput = s.mergeInput + out[17];
         s.mergeOutput = s.mergeOutput + out[18];
      }
   }

   private static long cpuNanos() {
      return !TIMED ? 0L : THREADS.getCurrentThreadCpuTime();
   }

   static long mixSeed(int x, int y, int z) {
      long h = x * -7046029254386353131L ^ y * -4417276706812531889L ^ z * 1609587929392839161L;
      h = (h ^ h >>> 30) * -4658895280553007687L;
      h = (h ^ h >>> 27) * -7723592293110705685L;
      return h ^ h >>> 31;
   }

   private int tint(SectionSnapshot snapshot, ThoriumMesher.Scratch s, BlockState state, int tintIndex) {
      if (tintIndex < 0) {
         return -1;
      } else if (tintIndex < s.tintCache.length && s.tintCache[tintIndex] != 0) {
         return s.tintCache[tintIndex];
      } else {
         BlockTintSource source = this.blockColors.getTintSource(state, tintIndex);
         int color = source == null ? -1 : source.colorInWorld(state, snapshot, s.pos) | 0xFF000000;
         if (tintIndex < s.tintCache.length) {
            s.tintCache[tintIndex] = color;
         }

         return color;
      }
   }

   private static float component(ThoriumMesher.Scratch s, int k, int axis) {
      return axis == 0 ? s.vx[k] : (axis == 1 ? s.vy[k] : s.vz[k]);
   }

   private int spriteId(ThoriumMesher.Scratch s, TextureAtlasSprite sprite) {
      int id = s.spriteIds.getInt(sprite);
      if (id < 0) {
         id = this.sprites.id(sprite);
         s.spriteIds.put(sprite, id);
      }

      return id;
   }

   private int gridTransform(ThoriumMesher.Scratch s, BakedQuad quad, TextureAtlasSprite sprite, int dir) {
      int[] uAxis = Dir.U[dir];
      int[] vAxis = Dir.V[dir];
      int ua = uAxis[0] != 0 ? 0 : (uAxis[1] != 0 ? 1 : 2);
      int va = vAxis[0] != 0 ? 0 : (vAxis[1] != 0 ? 1 : 2);
      float su0 = sprite.getU0();
      float sv0 = sprite.getV0();
      float sdu = sprite.getU1() - su0;
      float sdv = sprite.getV1() - sv0;
      int cornersSeen = 0;
      int transformMask = 255;

      for (int k = 0; k < 4; k++) {
         float cu = component(s, k, ua);
         float cv = component(s, k, va);
         boolean u1 = Math.abs(cu - 1.0F) < 1.0E-4F;
         boolean v1 = Math.abs(cv - 1.0F) < 1.0E-4F;
         if (!u1 && Math.abs(cu) > 1.0E-4F || !v1 && Math.abs(cv) > 1.0E-4F) {
            return -1;
         }

         int corner = u1 ? (v1 ? 2 : 1) : (v1 ? 3 : 0);
         cornersSeen |= 1 << corner;
         long uv = quad.packedUV(k);
         float tu = (UVPair.unpackU(uv) - su0) / sdu;
         float tv = (UVPair.unpackV(uv) - sv0) / sdv;
         float cs = QuadFormat.canonicalS(dir, s.vx[k], s.vy[k], s.vz[k]);
         float ct = QuadFormat.canonicalT(dir, s.vx[k], s.vy[k], s.vz[k]);

         for (int t = 0; t < 8; t++) {
            if ((transformMask & 1 << t) != 0
               && (Math.abs(QuadFormat.transformU(t, cs, ct) - tu) > 0.001F || Math.abs(QuadFormat.transformV(t, cs, ct) - tv) > 0.001F)) {
               transformMask &= ~(1 << t);
            }
         }

         if (transformMask == 0) {
            return -1;
         }
      }

      return cornersSeen != 15 ? -1 : Integer.numberOfTrailingZeros(transformMask);
   }

   private int material(ThoriumMesher.Scratch s, int spriteId, int color) {
      long key = MaterialRegistry.key(spriteId, color);
      int id = s.materialCache.get(key);
      if (id < 0) {
         id = this.materials.id(key);
         if (id >= 0) {
            s.materialCache.put(key, id);
         }
      }

      return id;
   }

   static void addFreeVertex(IntBuilder out, float x, float y, float z, int light, int color, float u, float v) {
      out.add(QuadFormat.encodePosition(x) | QuadFormat.encodePosition(y) << 16);
      out.add(QuadFormat.encodePosition(z) | light << 16);
      out.add(color);
      out.add(QuadFormat.encodeUnorm(u) | QuadFormat.encodeUnorm(v) << 16);
   }

   static final class PartsKey {
      final BlockStateModelPart[] parts;
      final boolean emissive;
      final int hash;

      PartsKey(List<BlockStateModelPart> list, boolean emissive) {
         this.parts = list.toArray(new BlockStateModelPart[0]);
         this.emissive = emissive;
         int h = emissive ? 1 : 0;

         for (BlockStateModelPart part : this.parts) {
            h = h * 31 + System.identityHashCode(part);
         }

         this.hash = h;
      }

      @Override
      public int hashCode() {
         return this.hash;
      }

      @Override
      public boolean equals(Object o) {
         if (o instanceof ThoriumMesher.PartsKey other && other.emissive == this.emissive && other.parts.length == this.parts.length) {
            for (int i = 0; i < this.parts.length; i++) {
               if (other.parts[i] != this.parts[i]) {
                  return false;
               }
            }

            return true;
         } else {
            return false;
         }
      }
   }

   static final class Scratch {
      final int[] ids = new int[5832];
      final int[] flags = new int[5832];
      final int[] occRows = new int[324];
      final int[] hidden = new int[6];
      final int[][] fullRows = new int[6][324];
      final int[] renderRows = new int[324];
      final int[] cullOnlyRows = new int[324];
      boolean lod;
      int smartLeaves;
      final int[] freeRows = new int[256];
      final IntBuilder[][] gridOut = new IntBuilder[2][6];
      final IntBuilder[] freeOut = new IntBuilder[3];
      final FloatBuilder centroids = new FloatBuilder();
      final Long2IntOpenHashMap materialCache = new Long2IntOpenHashMap();
      final List<BlockStateModelPart> parts = new ArrayList<>();
      final RandomSource random = RandomSource.create();
      final MutableBlockPos pos = new MutableBlockPos();
      final int[] tintCache = new int[8];
      final float[] vx = new float[4];
      final float[] vy = new float[4];
      final float[] vz = new float[4];
      final Reference2IntOpenHashMap<TextureAtlasSprite> spriteIds = new Reference2IntOpenHashMap();
      int mergeInput;
      int mergeOutput;
      final MeshKernel kernel = new MeshKernel();
      final IntBuilder cells = new IntBuilder();
      final IntBuilder quadData = new IntBuilder();
      int cellCount;
      int quadCount;
      int emitBound;
      int buildStamp;
      int[] paletteIds = new int[256];
      final IntBuilder fluids = new IntBuilder();
      int fluidCount;
      boolean fluidTableReady;
      final Reference2ObjectOpenHashMap<FluidState, FluidMesher.Info> fluidInfo = new Reference2ObjectOpenHashMap();
      final long[] faceKeys = new long[4096];
      final boolean[] faceVisible = new boolean[4096];
      final int[] fluidGroup = new int[5832];
      final float[] fluidHeight = new float[5832];
      final Reference2IntOpenHashMap<Fluid> fluidGroups = new Reference2IntOpenHashMap();
      int[] kernelOut = new int[MeshKernel.outputBound(4096)];
      final float[] shade = new float[6];
      final Reference2ObjectOpenHashMap<BlockStateModelPart, ThoriumMesher.Variant> singleVariants = new Reference2ObjectOpenHashMap();
      final Reference2ObjectOpenHashMap<BlockStateModelPart, ThoriumMesher.Variant> singleEmissive = new Reference2ObjectOpenHashMap();
      final HashMap<ThoriumMesher.PartsKey, ThoriumMesher.Variant> multiVariants = new HashMap<>();

      final Set<SpriteContents> animated = new ReferenceOpenHashSet<>();

      void noteAnimated(TextureAtlasSprite sprite, Set<SpriteContents> into) {
         if (sprite.contents().isAnimated()) {
            into.add(sprite.contents());
         }
      }

      Scratch() {
         this.materialCache.defaultReturnValue(-1);
         this.spriteIds.defaultReturnValue(-1);

         for (int l = 0; l < 2; l++) {
            for (int d = 0; d < 6; d++) {
               this.gridOut[l][d] = new IntBuilder();
            }
         }

         for (int l = 0; l < 3; l++) {
            this.freeOut[l] = new IntBuilder();
         }
      }

      void reset() {
         for (int l = 0; l < 2; l++) {
            for (int d = 0; d < 6; d++) {
               this.gridOut[l][d].clear();
            }
         }

         for (int l = 0; l < 3; l++) {
            this.freeOut[l].clear();
         }

         this.centroids.clear();
         this.mergeInput = 0;
         this.mergeOutput = 0;
      }
   }

   static final class Variant {
      final int[] quads;
      final int quadCount;
      final int[] slotTint;
      final int slots;
      final Set<SpriteContents> animated = new ReferenceOpenHashSet<>(0);
      int stamp = -1;
      int first;

      Variant(int[] quads, int quadCount, int[] slotTint, int slots) {
         this.quads = quads;
         this.quadCount = quadCount;
         this.slotTint = slotTint;
         this.slots = slots;
      }
   }
}
