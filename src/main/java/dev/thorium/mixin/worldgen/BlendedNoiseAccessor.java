package dev.thorium.mixin.worldgen;

import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({BlendedNoise.class})
public interface BlendedNoiseAccessor {
   @Accessor("minLimitNoise")
   PerlinNoise thorium$min();

   @Accessor("maxLimitNoise")
   PerlinNoise thorium$max();

   @Accessor("mainNoise")
   PerlinNoise thorium$main();

   @Accessor("xzMultiplier")
   double thorium$xzMultiplier();

   @Accessor("yMultiplier")
   double thorium$yMultiplier();

   @Accessor("xzFactor")
   double thorium$xzFactor();

   @Accessor("yFactor")
   double thorium$yFactor();

   @Accessor("smearScaleMultiplier")
   double thorium$smear();
}
