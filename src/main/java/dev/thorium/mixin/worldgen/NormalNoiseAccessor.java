package dev.thorium.mixin.worldgen;

import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({NormalNoise.class})
public interface NormalNoiseAccessor {
   @Accessor("first")
   PerlinNoise thorium$first();

   @Accessor("second")
   PerlinNoise thorium$second();

   @Accessor("valueFactor")
   double thorium$valueFactor();
}
