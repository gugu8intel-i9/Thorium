package dev.thorium.mixin.redstone;

import dev.thorium.config.ThoriumConfig;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RedstoneWireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({RedstoneWireBlock.class})
public abstract class RedstoneWireBlockMixin {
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
