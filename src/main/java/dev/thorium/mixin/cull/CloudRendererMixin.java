package dev.thorium.mixin.cull;

import dev.thorium.cull.CloudMesher;
import dev.thorium.cull.CloudView;
import java.nio.ByteBuffer;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft draws one face per cloud cell, all around the player; here only those near the view, merged into larger ones.
 * The parts belong together (see also CloudShaderMixin), so each is required.
 */
@Mixin(CloudRenderer.class)
public class CloudRendererMixin {
   @Shadow
   private boolean needsRebuild;
   @Shadow
   private CloudRenderer.TextureData texture;
   @Unique
   private final CloudView thorium$view = new CloudView();
   @Unique
   private final CloudMesher thorium$mesher = new CloudMesher();

   @Inject(method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V", at = @At("HEAD"), require = 1)
   private void thorium$look(int color, CloudStatus status, float bottomY, int range, Vec3 camera, long gameTime, float partialTicks, CallbackInfo ci) {
      if (this.thorium$view.update((float)(bottomY - camera.y))) {
         this.needsRebuild = true;
      }
   }

   @ModifyConstant(method = "getSizeForCloudDistance", constant = @Constant(intValue = 3), require = 1)
   private static int thorium$roomForFaces(int bytes) {
      return CloudMesher.FACE_BYTES;
   }

   @ModifyConstant(
      method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V", constant = @Constant(intValue = 3), require = 1
   )
   private int thorium$countFaces(int bytes) {
      return CloudMesher.FACE_BYTES;
   }

   @Inject(method = "encodeFace", at = @At("TAIL"), require = 1)
   private void thorium$oneCell(ByteBuffer faces, int x, int z, Direction direction, int flags, CallbackInfo ci) {
      faces.put((byte)1).put((byte)1);
   }

   @Inject(method = "buildMesh", at = @At("HEAD"), cancellable = true, require = 1)
   private void thorium$largerFaces(@Coerce Object position, ByteBuffer faces, int centerX, int centerZ, boolean extrude, int radius, CallbackInfo ci) {
      String side = ((Enum<?>)position).name();
      CloudRenderer.TextureData clouds = this.texture;
      if (clouds != null && (!extrude || !side.equals("INSIDE_CLOUDS"))) {
         this.thorium$mesher.build(
            faces, clouds.cells(), clouds.width(), clouds.height(), centerX, centerZ, side.equals("ABOVE_CLOUDS"), extrude, radius, this.thorium$view
         );
         ci.cancel();
      }
   }

   @Inject(method = "tryBuildCell", at = @At("HEAD"), cancellable = true, require = 1)
   private void thorium$skipUnseen(
      @Coerce Object relativePos, ByteBuffer faces, int cellX, int cellZ, boolean extrude, int x, int width, int z, int height, long[] cells, CallbackInfo ci
   ) {
      if (!this.thorium$view.mayShow(x, z)) {
         ci.cancel();
      }
   }
}
