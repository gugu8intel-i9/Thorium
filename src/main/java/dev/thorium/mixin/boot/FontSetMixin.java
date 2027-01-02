package dev.thorium.mixin.boot;

import com.mojang.blaze3d.font.GlyphProvider;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.font.FontOption;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sorts the characters by width only once scrambled text, the one thing that needs it, shows. */
@Mixin(FontSet.class)
abstract class FontSetMixin {
  @Shadow @Final private Int2ObjectMap<IntList> glyphsByWidth;
  @Shadow private List<GlyphProvider.Conditional> allProviders;
  @Unique private Set<FontOption> thoriumOptions = Set.of();
  @Unique private boolean thoriumSorting;

  @Shadow
  abstract List<GlyphProvider> selectProviders(
      List<GlyphProvider.Conditional> providers, Set<FontOption> options);

  @Inject(method = "selectProviders", at = @At("HEAD"), cancellable = true)
  void thoriumOnlySelect(
      List<GlyphProvider.Conditional> providers,
      Set<FontOption> options,
      CallbackInfoReturnable<List<GlyphProvider>> cir) {
    if (!this.thoriumSorting) {
      this.thoriumOptions = options;
      cir.setReturnValue(
          providers.stream()
              .filter(provider -> provider.filter().apply(options))
              .map(GlyphProvider.Conditional::provider)
              .toList());
    }
  }

  @Inject(method = "getRandomGlyph", at = @At("HEAD"))
  void thoriumSort(
      RandomSource unusedRandom, int unusedWidth, CallbackInfoReturnable<BakedGlyph> unusedCir) {
    if (this.glyphsByWidth.isEmpty()) {
      this.thoriumSorting = true;
      this.selectProviders(this.allProviders, this.thoriumOptions);
      this.thoriumSorting = false;
    }
  }
}
