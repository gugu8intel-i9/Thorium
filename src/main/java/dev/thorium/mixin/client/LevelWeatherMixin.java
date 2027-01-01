package dev.thorium.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.thorium.client.Features;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Level.class)
abstract class LevelWeatherMixin {
  @Shadow protected float rainLevel;

  @Shadow
  public abstract boolean isClientSide();

  @ModifyReturnValue(method = "getRainLevel", at = @At("RETURN"))
  float thoriumRain(float level) {
    return Features.WEATHER.on() && this.isClientSide()
        ? Features.WEATHER.kind.get() == 0 ? 0.0F : 1.0F
        : level;
  }

  @ModifyReturnValue(method = "getThunderLevel", at = @At("RETURN"))
  float thoriumThunder(float level) {
    return Features.WEATHER.on() && this.isClientSide()
        ? Features.WEATHER.kind.get() == 2 ? 1.0F : 0.0F
        : level;
  }

  /** Rules that depend on rain, such as riptide, keep using the real weather. */
  @ModifyExpressionValue(
      method = "isRaining",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getRainLevel(F)F"))
  float thoriumRealRain(float level) {
    return Features.WEATHER.on() ? this.rainLevel : level;
  }
}
