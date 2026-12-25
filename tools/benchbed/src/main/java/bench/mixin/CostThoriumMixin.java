package bench.mixin;

import bench.Cost;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.thorium.world.ThoriumWorld", remap = false)
public class CostThoriumMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
	private void bench$terrain(@Coerce Object target, int sky, boolean translucent, CallbackInfoReturnable<Boolean> cir) {
		if (Cost.skip(translucent ? "[water]" : "[terrain]")) cir.setReturnValue(true);
	}
}
