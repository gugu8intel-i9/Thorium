package dev.thorium.mixin.entity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import dev.thorium.cull.Culling;
import dev.thorium.entity.FastCubes;
import dev.thorium.misc.Benchmark;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher.PreparedFrame;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({LevelRenderer.class})
public class LevelRendererEntityMixin {
   @Inject(
      method = {"render"},
      at = {@At("HEAD")}
   )
   private void thorium$eye(
      GraphicsResourceAllocator resourceAllocator,
      DeltaTracker deltaTracker,
      boolean renderOutline,
      CameraRenderState cameraState,
      Matrix4fc modelViewMatrix,
      GpuBufferSlice terrainFog,
      Vector4f fogColor,
      boolean shouldRenderSky,
      CallbackInfo ci
   ) {
      FastCubes.setModelView(modelViewMatrix);
   }

   @Inject(
      method = {"render"},
      at = {@At("RETURN")}
   )
   private void thorium$endFrame(CallbackInfo ci) {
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
   private PreparedFrame thorium$prepare(FeatureRenderDispatcher dispatcher, SubmitNodeStorage storage, Operation<PreparedFrame> original) {
      long start = System.nanoTime();
      FastCubes.beginLevel();

      PreparedFrame var6;
      try {
         var6 = (PreparedFrame)original.call(new Object[]{dispatcher, storage});
      } finally {
         FastCubes.endLevel();
         FastCubes.statPrepareNanos = FastCubes.statPrepareNanos + (System.nanoTime() - start);
         FastCubes.statPrepares++;
      }

      return var6;
   }
}
