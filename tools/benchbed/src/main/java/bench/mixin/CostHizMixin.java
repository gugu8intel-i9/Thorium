package bench.mixin;

import bench.Cost;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.thorium.cull.HiZ", remap = false)
public class CostHizMixin {
	@Unique private boolean bench$readback;
	@Unique private final long[] bench$sum = new long[8];
	@Unique private long bench$t;

	@Inject(method = "capture", at = @At("HEAD"), cancellable = true, require = 0)
	private void bench$hiz(CallbackInfo ci) { if (Cost.skip("[depth capture]")) ci.cancel(); }

	/** "[raster]" gone means the read-back in its place, so a negative price is a win for the raster. */
	@Inject(method = "beginFrame", at = @At("HEAD"), require = 0)
	private void bench$mode(CallbackInfo ci) { this.bench$readback = Cost.skip("[raster]"); }

	@Inject(method = "usesRaster", at = @At("HEAD"), cancellable = true, require = 0)
	private void bench$raster(CallbackInfoReturnable<Boolean> cir) { if (this.bench$readback) cir.setReturnValue(false); }

	@Inject(method = "raster", at = @At("HEAD"), require = 0)
	private void bench$t0(CallbackInfo ci) { this.bench$t = System.nanoTime(); }

	@Inject(method = "raster", at = @At("RETURN"), require = 0)
	private void bench$t1(CallbackInfo ci) { if (!this.bench$readback) this.bench$sum[6] += System.nanoTime() - this.bench$t; }

	@Inject(method = "cullSections", at = @At("RETURN"), require = 0)
	private void bench$count(CallbackInfoReturnable<Integer> cir) {
		int m = this.bench$readback ? 1 : 0;
		this.bench$sum[m] += cir.getReturnValue();
		if (++this.bench$sum[2 + m] % 100 == 0 && m == 0)
			System.out.printf("[hidden] raster mode %.1f, read-back %.1f, raster+pyramid %.2f ms%n", (double)this.bench$sum[0] / this.bench$sum[2],
				(double)this.bench$sum[1] / Math.max(1, this.bench$sum[3]), this.bench$sum[6] / 1e6 / this.bench$sum[2]);
	}
}
