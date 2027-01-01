package dev.thorium.mixin.entity;

import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.thorium.entity.BoxShape;
import dev.thorium.entity.BoxShape.Tint;
import dev.thorium.entity.ModelFaces;
import net.minecraft.client.model.geom.ModelPart.Cube;
import net.minecraft.client.model.geom.ModelPart.Polygon;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Cube.class)
class ModelCubeMixin {
  @Shadow @Final public Polygon[] polygons;

  @Unique private @Nullable BoxShape thoriumShape;

  @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
  void thoriumDraw(
      Pose pose, VertexConsumer builder, int light, int overlay, int color, CallbackInfo ci) {
    if (!ModelFaces.isDrawing()) {
      return;
    }
    BoxShape shape = this.thoriumShape;
    if (shape == null || !shape.isOf(this.polygons)) {
      shape = new BoxShape(this.polygons);
      this.thoriumShape = shape;
    }
    if (ModelFaces.draw(shape, pose, builder, new Tint(light, overlay, color))) {
      ci.cancel();
    }
  }
}
