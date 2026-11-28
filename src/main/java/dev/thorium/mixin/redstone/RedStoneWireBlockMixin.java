package dev.thorium.mixin.redstone;

import dev.thorium.config.ThoriumConfig;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RedStoneWireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({RedStoneWireBlock.class})
public abstract class RedStoneWireBlockMixin {
   @Inject(
      method = {"useExperimentalEvaluator"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private static void thorium$fastRedstone(Level level, CallbackInfoReturnable<Boolean> cir) {
      if (ThoriumConfig.get().fastRedstone) {
         cir.setReturnValue(true);
      }
   }
}
