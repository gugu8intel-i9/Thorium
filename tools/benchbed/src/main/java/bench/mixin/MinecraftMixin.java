package bench.mixin;

import bench.GpuParts;
import net.minecraft.client.Minecraft;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public class MinecraftMixin {
	@Inject(method = "constructProfiler", at = @At("RETURN"), cancellable = true)
	private void bench$gpu(CallbackInfoReturnable<ProfilerFiller> cir) {
		if (GpuParts.ACTIVE) {
			cir.setReturnValue(ProfilerFiller.combine(cir.getReturnValue(), GpuParts.INSTANCE));
		}
	}

	@Inject(method = "renderFrame", at = @At("HEAD"))
	private void bench$frame(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		bench.Bench.frame();
		if (bench.Cost.ACTIVE) bench.Cost.frame();
	}
}
