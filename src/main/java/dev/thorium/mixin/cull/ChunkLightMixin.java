package dev.thorium.mixin.cull;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.world.ThoriumWorld;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Minecraft marks nine chunk columns for rebuilding whenever a chunk's light arrives; Thorium works
 * out which need it.
 */
@Mixin({ClientPacketListener.class})
public class ChunkLightMixin {
  @WrapOperation(
      method = {"enableChunkLight"},
      at = {
        @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;setSectionRangeDirty(IIIIII)V")
      })
  private void thoriumChunkLit(
      ClientLevel level, int x0, int y0, int z0, int x1, int y1, int z1, Operation<Void> original) {
    if (ThoriumWorld.INSTANCE.isActive()) {
      ThoriumWorld.INSTANCE.onChunkLit(x0 + 1, z0 + 1);
    } else {
      original.call(level, x0, y0, z0, x1, y1, z1);
    }
  }
}
