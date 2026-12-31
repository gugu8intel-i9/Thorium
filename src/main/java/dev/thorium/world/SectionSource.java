package dev.thorium.world;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import org.jspecify.annotations.Nullable;

public final class SectionSource {
   public static final SectionSource EMPTY = new SectionSource(null, null, null, null, 0);
   @Nullable
   final PalettedContainer<BlockState> states;
   @Nullable
   final byte[] blockLight;
   @Nullable
   final byte[] skyLight;
   @Nullable
   final byte[] skyColumns;
   final int uniformSky;

   private SectionSource(
      @Nullable PalettedContainer<BlockState> states, @Nullable byte[] blockLight, @Nullable byte[] skyLight, @Nullable byte[] skyColumns, int uniformSky
   ) {
      this.states = states;
      this.blockLight = blockLight;
      this.skyLight = skyLight;
      this.skyColumns = skyColumns;
      this.uniformSky = uniformSky;
   }

   public static SectionSource capture(ClientLevel level, int sectionX, int sectionY, int sectionZ) {
      boolean hasSky = level.dimensionType().hasSkyLight();
      if (sectionY >= level.getMinSectionY() && sectionY <= level.getMaxSectionY()) {
         LevelChunk chunk = level.getChunkSource().getChunk(sectionX, sectionZ, ChunkStatus.FULL, false);
         if (chunk == null) {
            return EMPTY;
         } else {
            LevelChunkSection section = chunk.getSections()[level.getSectionIndexFromSectionY(sectionY)];
            PalettedContainer<BlockState> states = section.hasOnlyAir() ? null : section.getStates().copy();
            SectionPos pos = SectionPos.of(sectionX, sectionY, sectionZ);
            // Not copied: Minecraft replaces visible light data instead of changing it.
            DataLayer block = level.getLightEngine().getLayerListener(LightLayer.BLOCK).getDataLayerData(pos);
            byte[] blockData = block != null && !block.isEmpty() ? block.getData() : null;
            byte[] skyData = null;
            byte[] skyColumns = null;
            int uniformSky = 0;
            if (hasSky) {
               LayerLightEventListener skyListener = level.getLightEngine().getLayerListener(LightLayer.SKY);
               DataLayer sky = skyListener.getDataLayerData(pos);
               if (sky != null && !sky.isEmpty()) {
                  skyData = sky.getData();
               } else {
                  skyColumns = new byte[256];
                  MutableBlockPos probe = new MutableBlockPos();
                  int y = SectionPos.sectionToBlockCoord(sectionY) + 15;
                  boolean uniform = true;
                  int first = -1;

                  for (int z = 0; z < 16; z++) {
                     for (int x = 0; x < 16; x++) {
                        probe.set(SectionPos.sectionToBlockCoord(sectionX) + x, y, SectionPos.sectionToBlockCoord(sectionZ) + z);
                        int value = skyListener.getLightValue(probe);
                        skyColumns[x + z * 16] = (byte)value;
                        if (first < 0) {
                           first = value;
                        } else if (value != first) {
                           uniform = false;
                        }
                     }
                  }

                  if (uniform) {
                     uniformSky = first;
                     skyColumns = null;
                  }
               }
            }

            return new SectionSource(states, blockData, skyData, skyColumns, uniformSky);
         }
      } else {
         return new SectionSource(null, null, null, null, hasSky && sectionY > level.getMaxSectionY() ? 15 : 0);
      }
   }

   BlockState get(int x, int y, int z, BlockState air) {
      return this.states == null ? air : (BlockState)this.states.get(x, y, z);
   }

   int light(int x, int y, int z) {
      int index = y << 8 | z << 4 | x;
      int block = this.blockLight == null ? 0 : this.blockLight[index >> 1] >> ((index & 1) << 2) & 15;
      int sky;
      if (this.skyLight != null) {
         sky = this.skyLight[index >> 1] >> ((index & 1) << 2) & 15;
      } else if (this.skyColumns != null) {
         sky = this.skyColumns[x + z * 16];
      } else {
         sky = this.uniformSky;
      }

      return block | sky << 4;
   }
}
