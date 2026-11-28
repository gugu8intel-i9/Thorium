package dev.thorium.mixin.worldgen;

import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({PerlinNoise.class})
public interface PerlinNoiseAccessor {
   @Accessor("noiseLevels")
   ImprovedNoise[] thorium$levels();

   @Accessor("amplitudes")
   DoubleList thorium$amplitudes();

   @Accessor("lowestFreqInputFactor")
   double thorium$inputFactor();

   @Accessor("lowestFreqValueFactor")
   double thorium$valueFactor();
}
