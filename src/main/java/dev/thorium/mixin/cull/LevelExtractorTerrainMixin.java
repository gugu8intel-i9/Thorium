package dev.thorium.mixin.cull;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.thorium.cull.Culling;
import dev.thorium.world.ThoriumSection;
import dev.thorium.world.ThoriumWorld;
import java.util.SortedSet;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({LevelExtractor.class})
public class LevelExtractorTerrainMixin {
  @Shadow @Nullable private ClientLevel level;
  @Shadow @Final private LevelRenderer levelRenderer;

  @Inject(
      method = {"setSectionDirty(IIIZ)V"},
      at = {@At("HEAD")},
      cancellable = true)
  private void thoriumMarkDirty(
      int sectionX, int sectionY, int sectionZ, boolean playerChanged, CallbackInfo ci) {
    if (ThoriumWorld.INSTANCE.isActive()) {
      ThoriumWorld.INSTANCE.markDirty(sectionX, sectionY, sectionZ, playerChanged);
      ci.cancel();
    }
  }

  @Inject(
      method = {"countRenderedSections"},
      at = {@At("HEAD")},
      cancellable = true)
  private void thoriumCountSections(CallbackInfoReturnable<Integer> cir) {
    if (ThoriumWorld.INSTANCE.isActive()) {
      int count = 0;

      for (ThoriumSection section : ThoriumWorld.INSTANCE.visibleSections()) {
        if (section.hasGeometry()) {
          count++;
        }
      }

      cir.setReturnValue(count);
    }
  }

  @Inject(
      method = {"extractVisibleBlockEntities"},
      at = {@At("TAIL")})
  private void thoriumExtractBlockEntities(
      Camera camera, float partialTick, LevelRenderState levelRenderState, CallbackInfo unusedCi) {
    if (!ThoriumWorld.INSTANCE.isActive() || this.level == null) {
      return;
    }
    BlockEntityRenderDispatcher dispatcher = this.levelRenderer.blockEntityRenderDispatcher();
    for (ThoriumSection section : ThoriumWorld.INSTANCE.visibleSections()) {
      for (BlockEntity blockEntity : section.blockEntities) {
        if (blockEntity.isRemoved() || Culling.isBlockEntityHidden(blockEntity)) {
          continue;
        }
        CrumblingOverlay cracks = thoriumCracks(this.level, blockEntity, camera.position());
        BlockEntityRenderState state =
            dispatcher.tryExtractRenderState(blockEntity, partialTick, cracks, false);
        if (state != null) {
          levelRenderState.blockEntityRenderStates.add(state);
        }
      }
    }
  }

  /** The cracks of a block that is being broken. */
  @Unique
  @Nullable
  private static CrumblingOverlay thoriumCracks(
      ClientLevel level, BlockEntity blockEntity, Vec3 camera) {
    BlockPos pos = blockEntity.getBlockPos();
    SortedSet<BlockDestructionProgress> progresses = level.destructionProgress().get(pos.asLong());
    if (progresses == null || progresses.isEmpty()) {
      return null;
    }
    PoseStack poseStack = new PoseStack();
    poseStack.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
    return new CrumblingOverlay(progresses.last().getProgress(), poseStack.last());
  }
}
