package dev.thorium.mixin.entity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.thorium.entity.ModelFaces;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher.PreparedFrame;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
class ModelWorldMixin {
  @WrapOperation(
      method = "render",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;prepareFrame("
                      + "Lnet/minecraft/client/renderer/SubmitNodeStorage;)Lnet/minecraft/client/"
                      + "renderer/feature/FeatureRenderDispatcher$PreparedFrame;"))
  PreparedFrame thoriumPrepareModels(
      FeatureRenderDispatcher dispatcher,
      SubmitNodeStorage models,
      Operation<PreparedFrame> original,
      @Local(argsOnly = true) CameraRenderState camera) {
    ModelFaces.beginWorld(camera);
    try {
      return original.call(dispatcher, models);
    } finally {
      ModelFaces.endWorld();
    }
  }
}
