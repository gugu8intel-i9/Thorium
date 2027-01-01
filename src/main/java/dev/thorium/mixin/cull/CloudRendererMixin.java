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
 * Minecraft draws one face per cloud cell, all around the player; here only those near the view,
 * merged into larger ones. The parts belong together (see also CloudShaderMixin), so each is
 * required.
 */
@Mixin(CloudRenderer.class)
public class CloudRendererMixin {
  @Shadow private boolean needsRebuild;
  @Shadow private CloudRenderer.TextureData texture;
  @Unique private final CloudView thoriumView = new CloudView();
  @Unique private final CloudMesher thoriumMesher = new CloudMesher();

  @Inject(
      method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V",
      at = @At("HEAD"),
      require = 1)
  private void thoriumLook(
      int unusedColor,
      CloudStatus unusedStatus,
      float bottomY,
      int unusedRange,
      Vec3 camera,
      long unusedGameTime,
      float unusedPartialTicks,
      CallbackInfo unusedCi) {
    this.needsRebuild = this.thoriumView.update((float) (bottomY - camera.y)) || this.needsRebuild;
  }

  @ModifyConstant(
      method = "getSizeForCloudDistance",
      constant = @Constant(intValue = 3),
      require = 1)
  private static int thoriumRoomForFaces(int unusedBytes) {
    return CloudMesher.FACE_BYTES;
  }

  @ModifyConstant(
      method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V",
      constant = @Constant(intValue = 3),
      require = 1)
  private int thoriumCountFaces(int unusedBytes) {
    return CloudMesher.FACE_BYTES;
  }

  @Inject(method = "encodeFace", at = @At("TAIL"), require = 1)
  private void thoriumOneCell(
      ByteBuffer faces,
      int unusedX,
      int unusedZ,
      Direction unusedDirection,
      int unusedFlags,
      CallbackInfo unusedCi) {
    faces.put((byte) 1).put((byte) 1);
  }

  @Inject(method = "buildMesh", at = @At("HEAD"), cancellable = true, require = 1)
  private void thoriumLargerFaces(
      @Coerce Object position,
      ByteBuffer faces,
      int centerX,
      int centerZ,
      boolean extrude,
      int radius,
      CallbackInfo ci) {
    String side = ((Enum<?>) position).name();
    CloudRenderer.TextureData clouds = this.texture;
    if (clouds != null && (!extrude || !side.equals("INSIDE_CLOUDS"))) {
      this.thoriumMesher.build(
          faces,
          clouds.cells(),
          clouds.width(),
          clouds.height(),
          centerX,
          centerZ,
          side.equals("ABOVE_CLOUDS"),
          extrude,
          radius,
          this.thoriumView);
      ci.cancel();
    }
  }

  @Inject(method = "tryBuildCell", at = @At("HEAD"), cancellable = true, require = 1)
  private void thoriumSkipUnseen(
      @Coerce Object unusedRelativePos,
      ByteBuffer unusedFaces,
      int unusedCellX,
      int unusedCellZ,
      boolean unusedExtrude,
      int x,
      int unusedWidth,
      int z,
      int unusedHeight,
      long[] unusedCells,
      CallbackInfo ci) {
    if (!this.thoriumView.mayShow(x, z)) {
      ci.cancel();
    }
  }
}
