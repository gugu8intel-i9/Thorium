package dev.thorium.world;

import dev.thorium.mesh.Grid;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

public final class SectionSnapshot implements BlockAndTintGetter {
   private static final BlockState AIR = Blocks.AIR.defaultBlockState();
   public final int sectionX;
   public final int sectionY;
   public final int sectionZ;
   private final SectionSource[] sources;
   private final ClientLevel level;
   private final CardinalLighting cardinalLighting;
   public final List<BlockEntity> blockEntities;
   /** Filled by {@link #expand}; they belong to the building thread and are reused for its next section. */
   public BlockState[] states;
   public byte[] light;
   private static final ThreadLocal<Work> WORK = ThreadLocal.withInitial(Work::new);
   private final BiomeTints tints;

   private SectionSnapshot(int sx, int sy, int sz, SectionSource[] sources, ClientLevel level, List<BlockEntity> blockEntities) {
      this.sectionX = sx;
      this.sectionY = sy;
      this.sectionZ = sz;
      this.sources = sources;
      this.level = level;
      this.cardinalLighting = level.cardinalLighting();
      this.blockEntities = blockEntities;
      this.tints = new BiomeTints(level, this.originX() - 1, this.originY() - 1, this.originZ() - 1);
   }

   public static SectionSnapshot capture(ClientLevel level, int sx, int sy, int sz, ConcurrentHashMap<Long, SectionSource> cache) {
      SectionSource[] sources = new SectionSource[27];

      for (int dy = -1; dy <= 1; dy++) {
         for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
               long key = SectionPos.asLong(sx + dx, sy + dy, sz + dz);
               int nx = sx + dx;
               int ny = sy + dy;
               int nz = sz + dz;
               SectionSource source = cache.computeIfAbsent(key, k -> SectionSource.capture(level, nx, ny, nz));
               sources[dx + 1 + (dz + 1) * 3 + (dy + 1) * 9] = source;
            }
         }
      }

      List<BlockEntity> blockEntities = new ArrayList<>();
      LevelChunk chunk = level.getChunkSource().getChunk(sx, sz, ChunkStatus.FULL, false);
      if (chunk != null) {
         for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
            if (SectionPos.blockToSectionCoord(blockEntity.getBlockPos().getY()) == sy) {
               blockEntities.add(blockEntity);
            }
         }
      }

      return new SectionSnapshot(sx, sy, sz, sources, level, blockEntities);
   }

   public void expand() {
      Work work = WORK.get();
      this.states = work.states;
      this.light = work.light;

      for (int py = 0; py < 18; py++) {
         int ly = py - 1;
         int sy = ly < 0 ? 0 : (ly > 15 ? 2 : 1);
         int iy = ly & 15;

         for (int pz = 0; pz < 18; pz++) {
            int lz = pz - 1;
            int sz = lz < 0 ? 0 : (lz > 15 ? 2 : 1);
            int iz = lz & 15;
            int base = Grid.index(0, py, pz);

            for (int px = 0; px < 18; px++) {
               int lx = px - 1;
               int sx = lx < 0 ? 0 : (lx > 15 ? 2 : 1);
               SectionSource source = this.sources[sx + sz * 3 + sy * 9];
               int ix = lx & 15;
               this.states[base + px] = source.get(ix, iy, iz, AIR);
               this.light[base + px] = (byte)source.light(ix, iy, iz);
            }
         }
      }
   }

   public int originX() {
      return SectionPos.sectionToBlockCoord(this.sectionX);
   }

   public int originY() {
      return SectionPos.sectionToBlockCoord(this.sectionY);
   }

   public int originZ() {
      return SectionPos.sectionToBlockCoord(this.sectionZ);
   }

   private int paddedIndex(BlockPos pos) {
      int px = pos.getX() - this.originX() + 1;
      int py = pos.getY() - this.originY() + 1;
      int pz = pos.getZ() - this.originZ() + 1;
      return px >= 0 && py >= 0 && pz >= 0 && px < 18 && py < 18 && pz < 18 ? Grid.index(px, py, pz) : -1;
   }

   public BlockState getBlockState(BlockPos pos) {
      int index = this.paddedIndex(pos);
      return index < 0 ? AIR : this.states[index];
   }

   public FluidState getFluidState(BlockPos pos) {
      return this.getBlockState(pos).getFluidState();
   }

   @Nullable
   public BlockEntity getBlockEntity(BlockPos pos) {
      for (BlockEntity blockEntity : this.blockEntities) {
         if (blockEntity.getBlockPos().equals(pos)) {
            return blockEntity;
         }
      }

      return null;
   }

   public int getBlockTint(BlockPos pos, ColorResolver resolver) {
      return this.tints.get(pos, resolver);
   }

   public CardinalLighting cardinalLighting() {
      return this.cardinalLighting;
   }

   public LevelLightEngine getLightEngine() {
      return this.level.getLightEngine();
   }

   public int getHeight() {
      return this.level.getHeight();
   }

   public int getMinY() {
      return this.level.getMinY();
   }

   private static final class Work {
      final BlockState[] states = new BlockState[5832];
      final byte[] light = new byte[5832];
   }
}
