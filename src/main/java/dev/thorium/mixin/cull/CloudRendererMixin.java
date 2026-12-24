package dev.thorium.mixin.cull;

import dev.thorium.cull.CloudView;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft sends the clouds all around the player to the graphics card; only those near the view are kept here. */
@Mixin(CloudRenderer.class)
public class CloudRendererMixin {
   @Shadow
   private boolean needsRebuild;
   @Unique
   private final CloudView thorium$view = new CloudView();

   @Inject(method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V", at = @At("HEAD"))
   private void thorium$look(int color, CloudStatus status, float bottomY, int range, Vec3 camera, long gameTime, float partialTicks, CallbackInfo ci) {
      if (this.thorium$view.update((float)(bottomY - camera.y))) {
         this.needsRebuild = true;
      }
   }

   @Inject(method = "tryBuildCell", at = @At("HEAD"), cancellable = true)
   private void thorium$skipUnseen(
      @Coerce Object relativePos, java.nio.ByteBuffer faces, int cellX, int cellZ, boolean extrude, int x, int width, int z, int height, long[] cells, CallbackInfo ci
   ) {
      if (!this.thorium$view.mayShow(x, z)) {
         ci.cancel();
      }
   }
}
