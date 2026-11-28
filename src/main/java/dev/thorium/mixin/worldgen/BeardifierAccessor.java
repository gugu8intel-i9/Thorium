package dev.thorium.mixin.worldgen;

import java.util.List;
import net.minecraft.world.level.levelgen.Beardifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({Beardifier.class})
public interface BeardifierAccessor {
   @Accessor("pieces")
   List<?> thorium$pieces();

   @Accessor("junctions")
   List<?> thorium$junctions();
}
