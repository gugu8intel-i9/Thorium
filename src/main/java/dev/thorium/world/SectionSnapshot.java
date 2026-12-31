package dev.thorium.world;

import dev.thorium.mesh.Grid;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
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
   private static final int LAYER_AFTER_ASKS = 16;
   private SectionSnapshot.@Nullable TintLayers tints;
   private final List<SectionSnapshot.TintLayers> allTints = new ArrayList<>(2);
   private static final Object MIXED = new Object();
   private final Object[] uniform = new Object[18];

   private SectionSnapshot(int sx, int sy, int sz, SectionSource[] sources, ClientLevel level, List<BlockEntity> blockEntities) {
      this.sectionX = sx;
      this.sectionY = sy;
      this.sectionZ = sz;
      this.sources = sources;
      this.level = level;
      this.cardinalLighting = level.cardinalLighting();
      this.blockEntities = blockEntities;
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
      int px = pos.getX() - this.originX() + 1;
      int py = pos.getY() - this.originY() + 1;
      int pz = pos.getZ() - this.originZ() + 1;
      if (px >= 0 && py >= 0 && pz >= 0 && px < 18 && py < 18 && pz < 18) {
         SectionSnapshot.TintLayers layers = this.tints;
         if (layers == null || layers.resolver != resolver) {
            layers = this.tintsFor(resolver);
         }

         int[] layer = layers.layers[py];
         if (layer == null) {
            if (++layers.asks[py] < 16) {
               Holder<Biome> biome = this.uniformBiome(py);
               return biome != null ? uniformTint(resolver, (Biome)biome.value(), pos.getX(), pos.getZ()) : this.mixedTint(resolver, pos);
            }

            layer = layers.layers[py] = this.tintLayer(resolver, pos.getY());
         }

         return layer[pz * 18 + px];
      } else {
         return this.level.getBlockTint(pos, resolver);
      }
   }

   private SectionSnapshot.TintLayers tintsFor(ColorResolver resolver) {
      for (SectionSnapshot.TintLayers t : this.allTints) {
         if (t.resolver == resolver) {
            return this.tints = t;
         }
      }

      SectionSnapshot.TintLayers tx = new SectionSnapshot.TintLayers(resolver);
      this.allTints.add(tx);
      return this.tints = tx;
   }

   @Nullable
   private Holder<Biome> uniformBiome(int py) {
      Object known = this.uniform[py];
      if (known == null) {
         int dist = (Integer)Minecraft.getInstance().options.biomeBlendRadius().get();
         Object biome = null;

         // Every biome the blur can reach from this layer (26.4: the level's own uncached lookup only knows plains).
         for (Object b : ColumnBiomes.square(this.level, this.originX() - 1 - dist, this.originY() - 1 + py, this.originZ() - 1 - dist, 18 + 2 * dist)) {
            if (biome == null) {
               biome = b;
            } else if (b != biome) {
               biome = MIXED;
               break;
            }
         }

         known = this.uniform[py] = biome == null ? MIXED : biome;
      }

      return known == MIXED ? null : (Holder)known;
   }

   private static int uniformTint(ColorResolver resolver, Biome biome, int x, int z) {
      int dist = (Integer)Minecraft.getInstance().options.biomeBlendRadius().get();
      if (dist == 0) {
         return resolver.getColor(biome, x, z);
      } else {
         int count = (dist * 2 + 1) * (dist * 2 + 1);
         int red = 0;
         int green = 0;
         int blue = 0;

         for (int cz = z - dist; cz <= z + dist; cz++) {
            for (int cx = x - dist; cx <= x + dist; cx++) {
               int color = resolver.getColor(biome, cx, cz);
               red += ARGB.red(color);
               green += ARGB.green(color);
               blue += ARGB.blue(color);
            }
         }

         return ARGB.color(red / count, green / count, blue / count);
      }
   }

   private int mixedTint(ColorResolver resolver, BlockPos pos) {
      int dist = (Integer)Minecraft.getInstance().options.biomeBlendRadius().get();
      if (dist == 0) {
         return this.level.getBlockTint(pos, resolver);
      } else {
         int size = 2 * dist + 1;
         int x0 = pos.getX() - dist;
         int z0 = pos.getZ() - dist;
         Holder<Biome>[] biomes = ColumnBiomes.square(this.level, x0, pos.getY(), z0, size);
         int red = 0;
         int green = 0;
         int blue = 0;

         for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
               int color = resolver.getColor((Biome)biomes[j * size + i].value(), x0 + i, z0 + j);
               red += ARGB.red(color);
               green += ARGB.green(color);
               blue += ARGB.blue(color);
            }
         }

         int count = size * size;
         return ARGB.color(red / count, green / count, blue / count);
      }
   }

   private int[] tintLayer(ColorResolver resolver, int y) {
      int dist = (Integer)Minecraft.getInstance().options.biomeBlendRadius().get();
      if (dist == 0) {
         int[] out = new int[324];
         MutableBlockPos at = new MutableBlockPos();

         for (int z = 0; z < 18; z++) {
            for (int x = 0; x < 18; x++) {
               at.set(this.originX() - 1 + x, y, this.originZ() - 1 + z);
               out[z * 18 + x] = resolver.getColor((Biome)this.level.getBiome(at).value(), at.getX(), at.getZ());
            }
         }

         return out;
      } else {
         int size = 18 + 2 * dist;
         int x0 = this.originX() - 1 - dist;
         int z0 = this.originZ() - 1 - dist;
         int stride = size + 1;
         Work work = WORK.get();
         if (work.red.length != stride * stride) {
            work.red = new int[stride * stride];
            work.green = new int[stride * stride];
            work.blue = new int[stride * stride];
         }

         // The first row and column are never written, so they stay 0.
         int[] red = work.red;
         int[] green = work.green;
         int[] blue = work.blue;
         Holder<Biome> same = this.uniformBiome(y - this.originY() + 1);
         Holder<Biome>[] biomes = same != null ? null : ColumnBiomes.square(this.level, x0, y, z0, size);

         for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
               int color = resolver.getColor((Biome)(same != null ? same : biomes[j * size + i]).value(), x0 + i, z0 + j);
               int k = (j + 1) * stride + i + 1;
               red[k] = ARGB.red(color) + red[k - 1] + red[k - stride] - red[k - stride - 1];
               green[k] = ARGB.green(color) + green[k - 1] + green[k - stride] - green[k - stride - 1];
               blue[k] = ARGB.blue(color) + blue[k - 1] + blue[k - stride] - blue[k - stride - 1];
            }
         }

         int count = (dist * 2 + 1) * (dist * 2 + 1);
         int w = 2 * dist + 1;
         int[] out = new int[324];

         for (int z = 0; z < 18; z++) {
            for (int x = 0; x < 18; x++) {
               int a = z * stride + x;
               int b = z * stride + x + w;
               int c = (z + w) * stride + x;
               int d = (z + w) * stride + x + w;
               out[z * 18 + x] = ARGB.color(
                  (red[d] - red[b] - red[c] + red[a]) / count,
                  (green[d] - green[b] - green[c] + green[a]) / count,
                  (blue[d] - blue[b] - blue[c] + blue[a]) / count
               );
            }
         }

         return out;
      }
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
      int[] red = new int[0];
      int[] green = new int[0];
      int[] blue = new int[0];
   }

   private static final class TintLayers {
      final ColorResolver resolver;
      final int[][] layers = new int[18][];
      final int[] asks = new int[18];

      TintLayers(ColorResolver resolver) {
         this.resolver = resolver;
      }
   }
}
