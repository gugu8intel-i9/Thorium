package dev.thorium.mixin.cull;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The cloud shader that knows faces of more than one cell. */
@Mixin(RenderPipelines.class)
class CloudShaderMixin {
  @WrapOperation(
      method = "lambda$clouds$0",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;withVertexShader("
                      + "Ljava/lang/String;)Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;"),
      require = 1)
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static RenderPipeline.Builder thoriumLargerFaces(
      RenderPipeline.Builder builder,
      String unusedShader,
      Operation<RenderPipeline.Builder> unusedOriginal) {
    return builder.withVertexShader(Identifier.fromNamespaceAndPath("thorium", "core/clouds"));
  }
}
