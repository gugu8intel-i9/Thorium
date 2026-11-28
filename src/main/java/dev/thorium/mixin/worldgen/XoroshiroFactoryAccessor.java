package dev.thorium.mixin.worldgen;

import net.minecraft.world.level.levelgen.XoroshiroRandomSource.XoroshiroPositionalRandomFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({XoroshiroPositionalRandomFactory.class})
public interface XoroshiroFactoryAccessor {
   @Accessor("seedLo")
   long thorium$lo();

   @Accessor("seedHi")
   long thorium$hi();
}
