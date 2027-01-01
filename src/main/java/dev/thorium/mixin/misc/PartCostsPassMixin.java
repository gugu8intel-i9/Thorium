package dev.thorium.mixin.misc;

import com.mojang.renderpearl.frontend.FrontendRenderPass;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import dev.thorium.misc.PartCosts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Leaves out Minecraft's own draws of the part "/thorium cost" is pricing. */
@Mixin(FrontendRenderPass.class)
public class PartCostsPassMixin {
  @Shadow private FrontendRenderPipeline boundPipeline;

  @Inject(
      method = {
        "draw",
        "drawIndexed",
        "drawMultipleIndexed",
        "drawIndexedIndirect",
        "drawIndirect",
        "multiDraw",
        "multiDrawIndexed"
      },
      at = @At("HEAD"),
      cancellable = true)
  private void thoriumLeaveOut(CallbackInfo ci) {
    if (PartCosts.INSTANCE.running()
        && this.boundPipeline != null
        && PartCosts.skipsPipeline(this.boundPipeline.name())) {
      ci.cancel();
    }
  }
}
