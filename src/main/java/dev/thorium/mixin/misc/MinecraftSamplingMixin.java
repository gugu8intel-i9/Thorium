package dev.thorium.mixin.misc;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.thorium.misc.GpuProfiler;
import dev.thorium.misc.SectionProfiler;
import net.minecraft.client.Minecraft;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({Minecraft.class})
public abstract class MinecraftSamplingMixin {
  @ModifyReturnValue(
      method = {"constructProfiler"},
      at = {@At("RETURN")})
  private ProfilerFiller thoriumSample(ProfilerFiller original) {
    ProfilerFiller withGpu = ProfilerFiller.combine(original, GpuProfiler.SECTIONS);
    return SectionProfiler.INSTANCE.isSampling()
        ? ProfilerFiller.combine(withGpu, SectionProfiler.INSTANCE)
        : withGpu;
  }
}
