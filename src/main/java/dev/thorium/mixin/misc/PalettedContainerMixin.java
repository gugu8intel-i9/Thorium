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

/**
 * Loading and saving chunks made a 16 KB array for every section and dropped it at once, which kept
 * the garbage collector busy.
 */
@Mixin({PalettedContainer.class})
class PalettedContainerMixin {
  @Unique private static final int THORIUM_CELLS = 4096;

  /** Both callers only read the array, before their next call. */
  @Unique
  private static final ThreadLocal<int[]> thoriumContents =
      ThreadLocal.withInitial(() -> new int[THORIUM_CELLS]);

  @Inject(
      method = {"reencodeContents"},
      at = {@At("HEAD")},
      cancellable = true)
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static <T> void thoriumReuseContents(
      BitStorage storage, Palette<T> from, Palette<T> to, CallbackInfoReturnable<int[]> cir) {
    if (storage.getSize() == THORIUM_CELLS) {
      int[] contents = thoriumContents.get();
      storage.unpack(contents);
      PaletteResize<T> noResize = PaletteResize.noResizeExpected();
      int last = -1;
      int id = -1;

      for (int i = 0; i < THORIUM_CELLS; i++) {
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
