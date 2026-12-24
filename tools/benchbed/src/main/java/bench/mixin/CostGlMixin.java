package bench.mixin;

import bench.Cost;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder")
public class CostGlMixin {
	@Inject(method = "presentTexture", at = @At("HEAD"), cancellable = true)
	private void bench$present(CallbackInfo ci) { if (Cost.skip("[copy to window]")) ci.cancel(); }

	@Inject(method = "clearColorAndDepthTextures", at = @At("HEAD"), cancellable = true)
	private void bench$clear(CallbackInfo ci) { if (Cost.skip("[clear colour and depth]")) ci.cancel(); }

	@Inject(method = "clearDepthTexture", at = @At("HEAD"), cancellable = true)
	private void bench$clearDepth(CallbackInfo ci) { if (Cost.skip("[clear depth]")) ci.cancel(); }
}
