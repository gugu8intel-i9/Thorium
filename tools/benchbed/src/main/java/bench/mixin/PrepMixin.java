package bench.mixin;

import bench.Ui;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Times how long the models of mobs and the like take to build, for the script command "prep". */
@Mixin(ModelFeatureRenderer.class)
public class PrepMixin {
	@Unique private long benchStart;

	@Inject(method = "buildGroup", at = @At("HEAD"))
	private void benchBegin(CallbackInfo cir) { benchStart = System.nanoTime(); }

	@Inject(method = "buildGroup", at = @At("RETURN"))
	private void benchEnd(CallbackInfo cir) { Ui.prepared(System.nanoTime() - benchStart); }
}
