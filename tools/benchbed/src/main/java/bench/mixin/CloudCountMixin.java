package bench.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.CloudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CloudRenderer.class)
public class CloudCountMixin {
	@Shadow private int quadCount;
	@Unique private int bench$frames;

	@Inject(method = "endFrame", at = @At("HEAD"))
	private void bench$count(CallbackInfo ci) {
		if (++bench$frames % 200 == 0) System.out.println("[clouds] faces " + quadCount + " vignette " + Minecraft.getInstance().gui.hud.vignetteBrightness);
	}
}
