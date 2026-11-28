package dev.thorium.mixin.misc;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.misc.Benchmark;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({FramerateLimitTracker.class})
public class FramerateLimitTrackerMixin {
   @Shadow
   @Final
   private Minecraft minecraft;

   @Inject(
      method = {"getFramerateLimit"},
      at = {@At("RETURN")},
      cancellable = true
   )
   private void thorium$limitUnfocused(CallbackInfoReturnable<Integer> cir) {
      int cap = ThoriumConfig.get().unfocusedFps;
      if (cap > 0 && !this.minecraft.isWindowActive() && !Benchmark.isRunning() && cir.getReturnValueI() > cap) {
         cir.setReturnValue(cap);
      }
   }
}
