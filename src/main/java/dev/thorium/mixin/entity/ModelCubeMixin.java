package dev.thorium.mixin.entity;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import dev.thorium.compat.Shaders;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.entity.FastCubes;
import dev.thorium.entity.TextureOpacity;
import net.minecraft.client.model.geom.ModelPart.Cube;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Cube.class})
public class ModelCubeMixin {
   @Unique
   private byte[] thorium$map;
   @Unique
   private float[] thorium$corners;
   @Unique
   private int thorium$cornerCount;
   @Unique
   private boolean thorium$checked;
   @Unique
   private final Object[] thorium$opacityKeys = new Object[4];
   @Unique
   private final boolean[] thorium$opacityCovers = new boolean[4];
   @Unique
   private int thorium$opacityNext;

   @Unique
   private boolean thorium$covered(TextureOpacity opacity) {
      for (int i = 0; i < 4; i++) {
         if (this.thorium$opacityKeys[i] == opacity) {
            return this.thorium$opacityCovers[i];
         }
      }

      boolean covers = FastCubes.covers(opacity, (Cube)(Object)this);
      int slot = this.thorium$opacityNext++ & 3;
      this.thorium$opacityKeys[slot] = opacity;
      this.thorium$opacityCovers[slot] = covers;
      return covers;
   }

   @Inject(
      method = {"compile"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$compile(Pose pose, VertexConsumer builder, int light, int overlay, int color, CallbackInfo ci) {
      if (ThoriumConfig.get().entityFaceCulling) {
         Cube self = (Cube)(Object)this;
         if (!this.thorium$checked) {
            float[] corners = new float[24];
            byte[] map = FastCubes.cornerMap(self, corners);
            int count = 0;
            if (map != null) {
               for (byte b : map) {
                  count = Math.max(count, b + 1);
               }
            }

            this.thorium$corners = corners;
            this.thorium$cornerCount = count;
            this.thorium$map = map;
            this.thorium$checked = true;
         }

         if (this.thorium$map != null) {
            TextureOpacity opacity = FastCubes.modelOpacity();
            int backFaces = 0;
            if (opacity == TextureOpacity.CULLED) {
               backFaces = 1;
            } else if (opacity != null && self.polygons.length == 6 && this.thorium$covered(opacity)) {
               backFaces = 2;
            }

            if (backFaces != 0 || !Shaders.SODIUM) {
               if (FastCubes.compile(self, this.thorium$map, this.thorium$corners, this.thorium$cornerCount, pose, builder, light, overlay, color, backFaces)) {
                  ci.cancel();
               }
            }
         }
      }
   }
}
