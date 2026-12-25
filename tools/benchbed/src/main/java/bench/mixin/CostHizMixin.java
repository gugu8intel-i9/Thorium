package bench.mixin;

import bench.Cost;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.thorium.cull.HiZ", remap = false)
public class CostHizMixin {
	@Inject(method = "capture", at = @At("HEAD"), cancellable = true, require = 0)
	private void bench$hiz(CallbackInfo ci) { if (Cost.skip("[depth capture]")) ci.cancel(); }
}
