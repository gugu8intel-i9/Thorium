package dev.thorium.mesh;

import dev.thorium.world.SectionSnapshot;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

final class FluidMesher {
   private final FluidStateModelSet models;

   FluidMesher(FluidStateModelSet models) {
      this.models = models;
   }

   static Fluid group(Fluid type) {
      return type instanceof FlowingFluid flowing ? flowing.getSource().getType() : type;
   }

   FluidMesher.Info info(ThoriumMesher mesher, ThoriumMesher.Scratch s, FluidState fluidState) {
      FluidMesher.Info info = (FluidMesher.Info)s.fluidInfo.get(fluidState);
      if (info == null) {
         FluidModel model = this.models.get(fluidState);
         TextureAtlasSprite still = model.stillMaterial().sprite();
         TextureAtlasSprite flowing = model.flowingMaterial().sprite();
         mesher.spriteIdCached(s, still);
         mesher.spriteIdCached(s, flowing);
         Fluid group = group(fluidState.getType());
         int id = s.fluidGroups.getInt(group);
         if (id <= 0) {
            id = s.fluidGroups.size() + 1;
            s.fluidGroups.put(group, id);
         }

         info = new FluidMesher.Info(model.layer().ordinal(), still, flowing, model.tintSource(), id, fluidState.getOwnHeight());
         s.fluidInfo.put(fluidState, info);
      }

      return info;
   }

   void gather(ThoriumMesher mesher, SectionSnapshot snapshot, ThoriumMesher.Scratch s, BlockState state, int index, int px, int py, int pz) {
      FluidState fluidState = state.getFluidState();
      FluidMesher.Info info = this.info(mesher, s, fluidState);
      TextureAtlasSprite still = info.still;
      TextureAtlasSprite flowing = info.flowing;
      s.noteAnimated(still, s.animated);
      s.noteAnimated(flowing, s.animated);
      BlockTintSource tintSource = info.tintSource;
      int tint = tintSource == null ? -1 : tintSource.colorInWorld(state, snapshot, s.pos) | 0xFF000000;
      int group = s.fluidGroup[index];
      int above = Grid.index(px, py + 1, pz);
      boolean top = s.fluidGroup[above] != group && (s.flags[above] & 2) == 0;
      IntBuilder r = s.fluids;
      r.add(index);
      r.add(info.layer);
      r.add(tint);
      r.add(group);
      r.add(Float.floatToRawIntBits(info.height));
      r.add(Float.floatToRawIntBits(still.getU0()));
      r.add(Float.floatToRawIntBits(still.getV0()));
      r.add(Float.floatToRawIntBits(still.getU1()));
      r.add(Float.floatToRawIntBits(still.getV1()));
      r.add(Float.floatToRawIntBits(flowing.getU0()));
      r.add(Float.floatToRawIntBits(flowing.getV0()));
      r.add(Float.floatToRawIntBits(flowing.getU1()));
      r.add(Float.floatToRawIntBits(flowing.getV1()));
      if (top) {
         Vec3 flow = fluidState.getFlow(snapshot, s.pos);
         float[] u = new float[4];
         float[] v = new float[4];
         TextureAtlasSprite sprite;
         if (flow.x == 0.0 && flow.z == 0.0) {
            sprite = still;
            u[0] = 0.0F;
            v[0] = 0.0F;
            u[1] = 0.0F;
            v[1] = 1.0F;
            u[2] = 1.0F;
            v[2] = 1.0F;
            u[3] = 1.0F;
            v[3] = 0.0F;
         } else {
            sprite = flowing;
            float angle = (float)Math.atan2(flow.z, flow.x) - (float) (Math.PI / 2);
            float sin = (float)Math.sin(angle) * 0.25F;
            float cos = (float)Math.cos(angle) * 0.25F;
            float[][] corners = new float[][]{{-1.0F, -1.0F}, {-1.0F, 1.0F}, {1.0F, 1.0F}, {1.0F, -1.0F}};

            for (int k = 0; k < 4; k++) {
               u[k] = 0.5F + corners[k][0] * cos - corners[k][1] * sin;
               v[k] = 0.5F + corners[k][0] * sin + corners[k][1] * cos;
            }
         }

         for (int k = 0; k < 4; k++) {
            r.add(Float.floatToRawIntBits(sprite.getU(u[k])));
            r.add(Float.floatToRawIntBits(sprite.getV(v[k])));
         }
      } else {
         for (int k = 0; k < 8; k++) {
            r.add(0);
         }
      }

      r.add(top ? 1 : 0);
      r.add(0);
      r.add(0);
   }

   static final class Info {
      final int layer;
      final TextureAtlasSprite still;
      final TextureAtlasSprite flowing;
      @Nullable
      final BlockTintSource tintSource;
      final int group;
      final float height;

      Info(int layer, TextureAtlasSprite still, TextureAtlasSprite flowing, @Nullable BlockTintSource tintSource, int group, float height) {
         this.layer = layer;
         this.still = still;
         this.flowing = flowing;
         this.tintSource = tintSource;
         this.group = group;
         this.height = height;
      }
   }
}
