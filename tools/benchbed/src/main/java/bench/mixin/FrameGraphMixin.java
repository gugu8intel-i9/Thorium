package bench.mixin;

import bench.GpuParts;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(FrameGraphBuilder.class)
public class FrameGraphMixin {
	@Redirect(method = "execute(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder$Inspector;)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder$Inspector;beforeExecutePass(Ljava/lang/String;)V"))
	private void bench$before(FrameGraphBuilder.Inspector inspector, String name) {
		inspector.beforeExecutePass(name);
		if (GpuParts.ACTIVE) GpuParts.INSTANCE.pushPass(name);
	}

	@Redirect(method = "execute(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder$Inspector;)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder$Inspector;afterExecutePass(Ljava/lang/String;)V"))
	private void bench$after(FrameGraphBuilder.Inspector inspector, String name) {
		if (GpuParts.ACTIVE) GpuParts.INSTANCE.pop();
		inspector.afterExecutePass(name);
	}
}
