package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.thorium.client.Features;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.client.ClientClockManager$ClientClockInstance")
public class ClientClockMixin {
   @ModifyReturnValue(method = "totalTicks", at = @At("RETURN"))
   private long thorium$time(long ticks) {
      return Features.TIME.on() ? Features.TIME.apply(ticks) : ticks;
   }

   @ModifyReturnValue(method = "partialTick", at = @At("RETURN"))
   private float thorium$still(float partial) {
      return Features.TIME.on() ? 0.0F : partial;
   }
}
