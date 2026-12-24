package dev.thorium.mixin.cull;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.compat.Shaders;
import dev.thorium.cull.Culling;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({LevelExtractor.class})
public class LevelExtractorMixin {
   @Shadow
   @Nullable
   private ClientLevel level;
   @Shadow
   @Final
   private LevelRenderer levelRenderer;

   @Inject(
      method = {"isEntityVisible"},
      at = {@At("RETURN")},
      cancellable = true
   )
   private void thorium$occludeEntity(Entity entity, Frustum frustum, double camX, double camY, double camZ, float partialTick, long gameTime, CallbackInfoReturnable<Boolean> cir) {
      if (cir.getReturnValueZ() && !Shaders.inShadowPass() && Culling.isEntityHidden(entity)) {
         cir.setReturnValue(false);
      }
   }

   @WrapOperation(
      method = {"extractVisibleBlockEntities"},
      require = 0,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;tryExtractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;FLnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;Z)Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;"
      )}
   )
   private BlockEntityRenderState thorium$cullBlockEntity(
      BlockEntityRenderDispatcher dispatcher,
      BlockEntity blockEntity,
      float partialTick,
      CrumblingOverlay breakProgress,
      boolean global,
      Operation<BlockEntityRenderState> original
   ) {
      return !global && Culling.isBlockEntityHidden(blockEntity)
         ? null
         : (BlockEntityRenderState)original.call(new Object[]{dispatcher, blockEntity, partialTick, breakProgress, global});
   }
}
