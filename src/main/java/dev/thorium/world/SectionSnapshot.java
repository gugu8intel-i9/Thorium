package dev.thorium.world;

import dev.thorium.mesh.Grid;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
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

/** A section and the blocks around it, copied so that another thread can build its mesh. */
public final class SectionSnapshot implements BlockAndTintGetter {
  private static final BlockState AIR = Blocks.AIR.defaultBlockState();
  private static final int SIDE = 3;
  private static final int LAST = Grid.SIZE - 1;
  private final SectionPos pos;
  private final SectionSource[] sources;
  private final ClientLevel level;
  private final CardinalLighting cardinalLighting;
  public final List<BlockEntity> blockEntities;

  /**
   * Filled by {@link #expand}; they belong to the building thread and are reused for its next
   * section.
   */
  private BlockState[] states;

  private byte[] light;
  private static final ThreadLocal<Work> WORK = ThreadLocal.withInitial(Work::new);
  private final BiomeTints tints;

  private SectionSnapshot(
      ClientLevel level, SectionPos pos, SectionSource[] sources, List<BlockEntity> blockEntities) {
    this.pos = pos;
    this.sources = sources;
    this.level = level;
    this.cardinalLighting = level.cardinalLighting();
    this.blockEntities = blockEntities;
    this.tints = new BiomeTints(level, this.originX() - 1, this.originY() - 1, this.originZ() - 1);
  }

  static SectionSnapshot capture(
      ClientLevel level, SectionPos pos, ConcurrentMap<SectionPos, SectionSource> cache) {
    SectionSource[] sources = new SectionSource[SIDE * SIDE * SIDE];
    for (int i = 0; i < sources.length; i++) {
      SectionPos at = pos.offset(i % SIDE - 1, i / (SIDE * SIDE) - 1, i / SIDE % SIDE - 1);
      sources[i] = cache.computeIfAbsent(at, key -> SectionSource.capture(level, key));
    }
    return new SectionSnapshot(level, pos, sources, blockEntities(level, pos));
  }

  private static List<BlockEntity> blockEntities(ClientLevel level, SectionPos pos) {
    LevelChunk chunk = level.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
    List<BlockEntity> found = new ArrayList<>();
    if (chunk != null) {
      for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
        if (SectionPos.blockToSectionCoord(blockEntity.getBlockPos().getY()) == pos.y()) {
          found.add(blockEntity);
        }
      }
    }
    return found;
  }

  /** Unpacks the section and one block around it. */
  public void expand() {
    Work work = WORK.get();
    this.states = work.states;
    this.light = work.light;
    for (int y = 0; y < Grid.SIZE; y++) {
      for (int z = 0; z < Grid.SIZE; z++) {
        int column = part(z) * SIDE + part(y) * SIDE * SIDE;
        int base = Grid.index(0, y, z);
        this.copy(this.sources[column], base, y, z);
        for (int x = 1; x < LAST; x++) {
          this.copy(this.sources[column + 1], base + x, y, z);
        }
        this.copy(this.sources[column + 2], base + LAST, y, z);
      }
    }
  }

  /** The block at a place, by {@link Grid#index}. */
  public BlockState state(int index) {
    return this.states[index];
  }

  /** Copies each block's light: from the sky in the upper half, from blocks in the lower. */
  public void copyLight(byte[] into) {
    System.arraycopy(this.light, 0, into, 0, this.light.length);
  }

  /** Which of the three sections along an axis a place is in. */
  private static int part(int at) {
    if (at == 0) {
      return 0;
    }
    return at == LAST ? 2 : 1;
  }

  private void copy(SectionSource source, int index, int y, int z) {
    int x = (index % Grid.SIZE - 1) & 15;
    int fromY = (y - 1) & 15;
    int fromZ = (z - 1) & 15;
    this.states[index] = source.get(x, fromY, fromZ, AIR);
    this.light[index] = (byte) source.light(x, fromY, fromZ);
  }

  /** The lowest x it covers. */
  public int originX() {
    return this.pos.minBlockX();
  }

  /** The lowest y it covers. */
  public int originY() {
    return this.pos.minBlockY();
  }

  /** The lowest z it covers. */
  public int originZ() {
    return this.pos.minBlockZ();
  }

  private int paddedIndex(BlockPos pos) {
    int px = pos.getX() - this.originX() + 1;
    int py = pos.getY() - this.originY() + 1;
    int pz = pos.getZ() - this.originZ() + 1;
    return inside(px) && inside(py) && inside(pz) ? Grid.index(px, py, pz) : -1;
  }

  private static boolean inside(int at) {
    return at >= 0 && at < Grid.SIZE;
  }

  @Override
  public BlockState getBlockState(BlockPos pos) {
    int index = this.paddedIndex(pos);
    return index < 0 ? AIR : this.states[index];
  }

  @Override
  public FluidState getFluidState(BlockPos pos) {
    return this.getBlockState(pos).getFluidState();
  }

  @Override
  @Nullable
  public BlockEntity getBlockEntity(BlockPos pos) {
    for (BlockEntity blockEntity : this.blockEntities) {
      if (blockEntity.getBlockPos().equals(pos)) {
        return blockEntity;
      }
    }

    return null;
  }

  @Override
  public int getBlockTint(BlockPos pos, ColorResolver resolver) {
    return this.tints.get(pos, resolver);
  }

  @Override
  public CardinalLighting cardinalLighting() {
    return this.cardinalLighting;
  }

  @Override
  public LevelLightEngine getLightEngine() {
    return this.level.getLightEngine();
  }

  @Override
  public int getHeight() {
    return this.level.getHeight();
  }

  @Override
  public int getMinY() {
    return this.level.getMinY();
  }

  private static final class Work {
    final BlockState[] states = new BlockState[Grid.VOLUME];
    final byte[] light = new byte[Grid.VOLUME];
  }
}
