package bench.mixin;

import bench.Cost;
import com.mojang.renderpearl.frontend.FrontendRenderPass;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FrontendRenderPass.class)
public class CostMixin {
	@Shadow private FrontendRenderPipeline boundPipeline;

	@Inject(method = {"draw", "drawIndexed", "drawMultipleIndexed", "drawIndexedIndirect", "multiDraw", "multiDrawIndexed"}, at = @At("HEAD"), cancellable = true, require = 0)
	private void bench$cost(CallbackInfo ci) {
		if (Cost.ACTIVE && this.boundPipeline != null && Cost.skip(this.boundPipeline.name())) ci.cancel();
	}
}
