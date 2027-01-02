package dev.thorium.mixin.cull;

import com.llamalad7.mixinextras.sugar.Local;
import dev.thorium.cull.Clouds;
import java.nio.ByteBuffer;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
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
class CloudRendererMixin {
  @Shadow private boolean needsRebuild;
  @Shadow private CloudRenderer.TextureData texture;

  @Inject(
      method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V",
      at = @At("HEAD"),
      require = 1)
  void thoriumLook(
      CallbackInfo unusedCi,
      @Local(argsOnly = true, ordinal = 0) float bottomY,
      @Local(argsOnly = true) Vec3 camera) {
    this.needsRebuild = Clouds.follow((float) (bottomY - camera.y)) || this.needsRebuild;
  }

  @ModifyConstant(
      method = "getSizeForCloudDistance",
      constant = @Constant(intValue = 3),
      require = 1)
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static int thoriumRoomForFaces(int unusedBytes) {
    return Clouds.FACE_BYTES;
  }

  @ModifyConstant(
      method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V",
      constant = @Constant(intValue = 3),
      require = 1)
  int thoriumCountFaces(int unusedBytes) {
    return Clouds.FACE_BYTES;
  }

  @Inject(method = "encodeFace", at = @At("TAIL"), require = 1)
  void thoriumOneCell(CallbackInfo unusedCi, @Local(argsOnly = true) ByteBuffer faces) {
    faces.put((byte) 1).put((byte) 1);
  }

  @Inject(method = "buildMesh", at = @At("HEAD"), cancellable = true, require = 1)
  void thoriumLargerFaces(
      @Coerce Object position,
      ByteBuffer faces,
      int centerX,
      int centerZ,
      boolean extrude,
      int radius,
      CallbackInfo ci) {
    CloudRenderer.TextureData clouds = this.texture;
    Clouds.Seen seen = extrude ? thoriumSeen(position) : Clouds.Seen.FLAT;
    if (clouds != null
        && seen != null
        && Clouds.build(faces, clouds, new Clouds.Spot(centerX, centerZ, radius, seen))) {
      ci.cancel();
    }
  }

  /** Nothing when the camera is inside the clouds. */
  @Unique
  private static Clouds.@Nullable Seen thoriumSeen(Object position) {
    return switch (((Enum<?>) position).name()) {
      case "ABOVE_CLOUDS" -> Clouds.Seen.FROM_ABOVE;
      case "BELOW_CLOUDS" -> Clouds.Seen.FROM_BELOW;
      default -> null;
    };
  }

  @Inject(method = "tryBuildCell", at = @At("HEAD"), cancellable = true, require = 1)
  void thoriumSkipUnseen(
      CallbackInfo ci,
      @Local(argsOnly = true, ordinal = 2) int x,
      @Local(argsOnly = true, ordinal = 4) int z) {
    if (!Clouds.mayShow(x, z)) {
      ci.cancel();
    }
  }
}
