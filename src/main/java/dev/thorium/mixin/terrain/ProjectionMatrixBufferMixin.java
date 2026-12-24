package dev.thorium.mixin.terrain;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import dev.thorium.render.ProjectionCapture;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps a CPU copy of each projection matrix so terrain can use one combined matrix per corner. */
@Mixin(ProjectionMatrixBuffer.class)
public class ProjectionMatrixBufferMixin {
   @Shadow
   @Final
   private GpuBuffer buffer;

   @Inject(method = "writeBuffer", at = @At("HEAD"))
   private void thorium$capture(Matrix4f projectionMatrix, CallbackInfoReturnable<?> cir) {
      ProjectionCapture.written(this.buffer, projectionMatrix);
   }

   @Inject(method = "close", at = @At("HEAD"))
   private void thorium$forget(CallbackInfo ci) {
      ProjectionCapture.forget(this.buffer);
   }
}
