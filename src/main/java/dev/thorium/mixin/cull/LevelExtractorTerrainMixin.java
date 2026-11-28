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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({LevelExtractor.class})
public class LevelExtractorTerrainMixin {
   @Shadow
   @Nullable
   private ClientLevel level;
   @Shadow
   @Final
   private LevelRenderer levelRenderer;

   @Inject(
      method = {"setSectionDirty(IIIZ)V"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$markDirty(int sectionX, int sectionY, int sectionZ, boolean playerChanged, CallbackInfo ci) {
      if (ThoriumWorld.INSTANCE.isActive()) {
         ThoriumWorld.INSTANCE.markDirty(sectionX, sectionY, sectionZ, playerChanged);
         ci.cancel();
      }
   }

   @Inject(
      method = {"countRenderedSections"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$countSections(CallbackInfoReturnable<Integer> cir) {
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
      at = {@At("TAIL")}
   )
   private void thorium$extractBlockEntities(Camera camera, float partialTick, LevelRenderState levelRenderState, CallbackInfo ci) {
      if (ThoriumWorld.INSTANCE.isActive() && this.level != null) {
         Vec3 cameraPos = camera.position();
         PoseStack poseStack = new PoseStack();
         BlockEntityRenderDispatcher dispatcher = this.levelRenderer.blockEntityRenderDispatcher();

         for (ThoriumSection section : ThoriumWorld.INSTANCE.visibleSections()) {
            for (BlockEntity blockEntity : section.blockEntities) {
               if (!blockEntity.isRemoved() && !Culling.isBlockEntityHidden(blockEntity)) {
                  BlockPos blockPos = blockEntity.getBlockPos();
                  SortedSet<BlockDestructionProgress> progresses = (SortedSet<BlockDestructionProgress>)this.level.destructionProgress().get(blockPos.asLong());
                  CrumblingOverlay breakProgress = null;
                  if (progresses != null && !progresses.isEmpty()) {
                     poseStack.pushPose();
                     poseStack.translate(blockPos.getX() - cameraPos.x, blockPos.getY() - cameraPos.y, blockPos.getZ() - cameraPos.z);
                     breakProgress = new CrumblingOverlay(progresses.last().getProgress(), poseStack.last());
                     poseStack.popPose();
                  }

                  BlockEntityRenderState state = dispatcher.tryExtractRenderState(blockEntity, partialTick, breakProgress, false);
                  if (state != null) {
                     levelRenderState.blockEntityRenderStates.add(state);
                  }
               }
            }
         }
      }
   }
}
