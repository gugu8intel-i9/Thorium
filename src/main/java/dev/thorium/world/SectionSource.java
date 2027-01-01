package dev.thorium.world;

import java.util.Arrays;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import org.jspecify.annotations.Nullable;

/** The blocks and light of one section, copied so that another thread can read them. */
public final class SectionSource {
  private static final int SIZE = 16;
  private static final int FULL = 15;
  private static final Light DARK = new Light(null, null, 0);
  private static final Light OPEN_SKY = new Light(null, null, FULL);
  private static final SectionSource EMPTY = new SectionSource(null, DARK, DARK);
  private static final SectionSource ABOVE = new SectionSource(null, DARK, OPEN_SKY);
  @Nullable private final PalettedContainer<BlockState> states;
  private final Light block;
  private final Light sky;

  /** One kind of light: stored for each block, the same down each column, or the same all over. */
  private static final class Light {
    private final byte @Nullable [] blocks;
    private final byte @Nullable [] columns;
    private final int all;

    Light(byte @Nullable [] blocks, byte @Nullable [] columns, int all) {
      this.blocks = blocks;
      this.columns = columns;
      this.all = all;
    }

    int at(int x, int y, int z) {
      if (this.blocks != null) {
        int index = y << 8 | z << 4 | x;
        return this.blocks[index >> 1] >> ((index & 1) << 2) & FULL;
      }
      return this.columns == null ? this.all : this.columns[x + z * SIZE];
    }
  }

  private SectionSource(@Nullable PalettedContainer<BlockState> states, Light block, Light sky) {
    this.states = states;
    this.block = block;
    this.sky = sky;
  }

  public static SectionSource capture(ClientLevel level, SectionPos pos) {
    boolean hasSky = level.dimensionType().hasSkyLight();
    if (pos.y() > level.getMaxSectionY()) {
      return hasSky ? ABOVE : EMPTY;
    }
    LevelChunk chunk =
        pos.y() < level.getMinSectionY()
            ? null
            : level.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
    if (chunk == null) {
      return EMPTY;
    }
    LevelChunkSection section = chunk.getSections()[level.getSectionIndexFromSectionY(pos.y())];
    PalettedContainer<BlockState> states = section.hasOnlyAir() ? null : section.getStates().copy();
    Light block = stored(level.getLightEngine().getLayerListener(LightLayer.BLOCK), pos);
    return new SectionSource(states, block == null ? DARK : block, hasSky ? sky(level, pos) : DARK);
  }

  /** Not copied: Minecraft replaces visible light data instead of changing it. */
  @Nullable
  private static Light stored(LayerLightEventListener light, SectionPos pos) {
    DataLayer layer = light.getDataLayerData(pos);
    if (layer == null || layer.isEmpty()) {
      return null;
    }
    return new Light(layer.getData(), null, 0);
  }

  /** Where none is stored it comes straight from above, the same for each column. */
  private static Light sky(ClientLevel level, SectionPos pos) {
    LayerLightEventListener light = level.getLightEngine().getLayerListener(LightLayer.SKY);
    Light stored = stored(light, pos);
    if (stored != null) {
      return stored;
    }
    byte[] columns = new byte[SIZE * SIZE];
    MutableBlockPos probe = new MutableBlockPos();
    for (int i = 0; i < columns.length; i++) {
      probe.set(pos.minBlockX() + i % SIZE, pos.maxBlockY(), pos.minBlockZ() + i / SIZE);
      columns[i] = (byte) light.getLightValue(probe);
    }
    byte[] same = new byte[columns.length];
    Arrays.fill(same, columns[0]);
    return Arrays.equals(columns, same)
        ? new Light(null, null, columns[0])
        : new Light(null, columns, 0);
  }

  BlockState get(int x, int y, int z, BlockState air) {
    return this.states == null ? air : this.states.get(x, y, z);
  }

  int light(int x, int y, int z) {
    return this.block.at(x, y, z) | this.sky.at(x, y, z) << 4;
  }
}
