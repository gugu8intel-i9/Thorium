package dev.thorium.mixin.worldgen;

import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.DensityFunctions.BeardifierOrMarker;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({NoiseChunk.class})
public interface NoiseChunkAccessor {
   @Accessor("blender")
   Blender thorium$blender();

   @Accessor("beardifier")
   BeardifierOrMarker thorium$beardifier();
}
