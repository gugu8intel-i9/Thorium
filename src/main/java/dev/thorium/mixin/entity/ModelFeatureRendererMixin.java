package dev.thorium.mixin.entity;

import dev.thorium.entity.ModelFaces;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.Submit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelFeatureRenderer.class)
class ModelFeatureRendererMixin {
  @Inject(method = "prepareModel", at = @At("HEAD"))
  void thoriumBeginModel(Submit<?> model, CallbackInfo unusedCi) {
    ModelFaces.beginModel(model);
  }

  @Inject(method = "prepareModel", at = @At("RETURN"))
  void thoriumEndModel(CallbackInfo unusedCi) {
    ModelFaces.endModel();
  }
}
