package dev.thorium.mixin.terrain;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Minecraft turns the entity outline effect on whenever a player exists, so every frame it clears a screen-sized
 * outline buffer and blends it over the whole screen, even with nothing glowing. Turned off for frames without any
 * outlined thing: two full-screen passes saved, nothing looks different.
 */
@Mixin(LevelRenderer.class)
public class EntityOutlineSkipMixin {
   @Shadow
   @Final
   private LevelRenderState levelRenderState;

   @ModifyExpressionValue(
      method = "render",
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;prepareFrame(Lnet/minecraft/client/renderer/SubmitNodeStorage;)Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;"
      )
   )
   private FeatureRenderDispatcher.PreparedFrame thorium$skipEmptyOutlines(FeatureRenderDispatcher.PreparedFrame frame) {
      if (!frame.hasAnyOutline()) {
         this.levelRenderState.shouldShowEntityOutlines = false;
      }

      return frame;
   }
}
