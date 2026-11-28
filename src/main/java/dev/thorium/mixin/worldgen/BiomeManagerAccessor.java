package dev.thorium.mixin.worldgen;

import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeManager.NoiseBiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({BiomeManager.class})
public interface BiomeManagerAccessor {
   @Accessor("biomeZoomSeed")
   long thorium$zoomSeed();

   @Accessor("noiseBiomeSource")
   NoiseBiomeSource thorium$source();
}
