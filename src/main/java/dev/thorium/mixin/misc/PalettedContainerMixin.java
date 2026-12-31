package dev.thorium.mixin.misc;

import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PaletteResize;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Loading and saving chunks made a 16 KB array for every section and dropped it at once, which kept the garbage collector busy. */
@Mixin({PalettedContainer.class})
public class PalettedContainerMixin {
   /** Both callers only read the array, before their next call. */
   @Unique
   private static final ThreadLocal<int[]> thorium$contents = ThreadLocal.withInitial(() -> new int[4096]);

   @Inject(method = {"reencodeContents"}, at = {@At("HEAD")}, cancellable = true)
   private static <T> void thorium$reuseContents(BitStorage storage, Palette<T> from, Palette<T> to, CallbackInfoReturnable<int[]> cir) {
      if (storage.getSize() == 4096) {
         int[] contents = thorium$contents.get();
         storage.unpack(contents);
         PaletteResize<T> noResize = PaletteResize.noResizeExpected();
         int last = -1;
         int id = -1;

         for (int i = 0; i < 4096; i++) {
            int value = contents[i];
            if (value != last) {
               last = value;
               id = to.idFor(from.valueFor(value), noResize);
            }

            contents[i] = id;
         }

         cir.setReturnValue(contents);
      }
   }
}
