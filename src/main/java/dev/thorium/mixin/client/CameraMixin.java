package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.thorium.client.ZoomState;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Camera.class)
public class CameraMixin {
   @ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
   private float thorium$zoom(float fov) {
      float zoom = ZoomState.update();
      return zoom == 1.0F ? fov : fov / zoom;
   }
}
