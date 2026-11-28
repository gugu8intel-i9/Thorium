package dev.thorium.mixin.entity;

import dev.thorium.entity.FastCubes;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.Submit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ModelFeatureRenderer.class})
public class ModelFeatureRendererMixin {
   @Inject(
      method = {"prepareModel"},
      at = {@At("HEAD")}
   )
   private void thorium$begin(Submit<?> submit, CallbackInfo ci) {
      FastCubes.beginModel(submit.renderType(), submit.tintedColor(), submit.sprite() == null && submit.sheetedDecalPose() == null);
   }

   @Inject(
      method = {"prepareModel"},
      at = {@At("RETURN")}
   )
   private void thorium$end(Submit<?> submit, CallbackInfo ci) {
      FastCubes.endModel();
   }
}
