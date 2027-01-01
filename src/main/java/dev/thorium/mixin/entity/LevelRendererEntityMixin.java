package dev.thorium.mixin.entity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.thorium.cull.Culling;
import dev.thorium.entity.FastCubes;
import dev.thorium.misc.Benchmark;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher.PreparedFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({LevelRenderer.class})
public class LevelRendererEntityMixin {
   @Inject(
      method = {"render"},
      at = {@At("RETURN")}
   )
   private void thoriumEndFrame(CallbackInfo ci) {
      Culling.endFrame();
      Benchmark.onFrame();
   }

   @WrapOperation(
      method = {"render"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;prepareFrame(Lnet/minecraft/client/renderer/SubmitNodeStorage;)Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;"
      )}
   )
   private PreparedFrame thoriumPrepare(FeatureRenderDispatcher dispatcher, SubmitNodeStorage storage, Operation<PreparedFrame> original) {
      long start = System.nanoTime();
      FastCubes.beginLevel();
      try {
         return original.call(dispatcher, storage);
      } finally {
         FastCubes.endLevel();
         FastCubes.statPrepareNanos += System.nanoTime() - start;
         FastCubes.statPrepares++;
      }
   }
}
