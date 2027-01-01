package dev.thorium.mixin.cull;

import dev.thorium.cull.Culling;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({QuadParticleGroup.class})
public class QuadParticleGroupMixin {
  @Redirect(
      method = {"extractRenderState"},
      at = {
        @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/culling/Frustum;pointInFrustum(DDD)Z")
      })
  private boolean thoriumCullParticle(Frustum frustum, double x, double y, double z) {
    return frustum.pointInFrustum(x, y, z) && !Culling.isParticleHidden(x, y, z);
  }
}
