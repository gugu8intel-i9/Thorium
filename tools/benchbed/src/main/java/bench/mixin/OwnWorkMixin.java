package bench.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Times Thorium's per-frame work on the render thread. */
@Pseudo
@Mixin(targets = "dev.thorium.world.ThoriumWorld", remap = false)
public class OwnWorkMixin {
	@Unique private long bench$from;

	@Inject(method = "beginFrame", at = @At("HEAD"), require = 0)
	private void bench$begin(CallbackInfo ci) {
		this.bench$from = System.nanoTime();
	}

	@Inject(method = "beginFrame", at = @At("RETURN"), require = 0)
	private void bench$end(CallbackInfo ci) {
		bench.Bench.own(System.nanoTime() - this.bench$from);
	}
}
