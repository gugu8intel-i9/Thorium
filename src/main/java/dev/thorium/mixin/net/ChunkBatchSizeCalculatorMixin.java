package dev.thorium.mixin.net;

import dev.thorium.net.ChunkPacer;
import net.minecraft.client.multiplayer.ChunkBatchSizeCalculator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({ChunkBatchSizeCalculator.class})
public abstract class ChunkBatchSizeCalculatorMixin {
   @Inject(
      method = {"getDesiredChunksPerTick"},
      at = {@At("RETURN")},
      cancellable = true
   )
   private void thorium$pace(CallbackInfoReturnable<Float> cir) {
      cir.setReturnValue(ChunkPacer.INSTANCE.apply(cir.getReturnValueF()));
   }
}
