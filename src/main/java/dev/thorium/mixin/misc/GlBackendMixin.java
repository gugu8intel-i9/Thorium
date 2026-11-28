package dev.thorium.mixin.misc;

import dev.thorium.config.ThoriumConfig;
import java.util.Locale;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
   targets = {"com.mojang.blaze3d.opengl.GlBackend"}
)
public class GlBackendMixin {
   @Inject(
      method = {"setWindowHints"},
      at = {@At("TAIL")}
   )
   private void thorium$noErrorContext(CallbackInfo ci) {
      boolean mac = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
      if (ThoriumConfig.get().noErrorContext && !mac && !Boolean.getBoolean("thorium.glDebug")) {
         GLFW.glfwWindowHint(139274, 1);
      }
   }
}
