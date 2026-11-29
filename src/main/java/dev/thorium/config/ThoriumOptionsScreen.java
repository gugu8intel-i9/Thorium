package dev.thorium.config;

import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.OptionInstance.IntRange;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

public final class ThoriumOptionsScreen extends OptionsSubScreen {
   public ThoriumOptionsScreen(Screen lastScreen, Options options) {
      super(lastScreen, options, Component.translatable("thorium.options.title"));
   }

   private static OptionInstance<Boolean> toggle(String key, boolean value, Consumer<Boolean> setter) {
      return OptionInstance.createBoolean(
         "thorium.options." + key, OptionInstance.cachedConstantTooltip(Component.translatable("thorium.options." + key + ".tooltip")), value, setter::accept
      );
   }

   private static OptionInstance<Integer> slider(String key, int min, int max, int value, IntFunction<Component> label, IntConsumer setter) {
      return new OptionInstance<>(
         "thorium.options." + key,
         OptionInstance.cachedConstantTooltip(Component.translatable("thorium.options." + key + ".tooltip")),
         (caption, v) -> Options.genericValueLabel(caption, label.apply(v)),
         new IntRange(min, max),
         value,
         v -> setter.accept(v)
      );
   }

   private static Component blocksOrOff(int value) {
      return value == 0 ? Component.translatable("options.off") : Component.translatable("thorium.options.blocks", new Object[]{value});
   }

   protected void addOptions() {
      ThoriumConfig c = ThoriumConfig.get();
      this.list.addHeader(Component.translatable("thorium.options.header.terrain"));
      this.list
         .addSmall(
            new OptionInstance[]{
               toggle("terrainRenderer", c.terrainRenderer, v -> c.terrainRenderer = v),
               toggle("faceCulling", c.faceCulling, v -> c.faceCulling = v),
               toggle("smartLeaves", c.smartLeaves, v -> c.smartLeaves = v),
               toggle("gpuCulling", c.gpuCulling, v -> c.gpuCulling = v),
               toggle("fastTextureFiltering", c.fastTextureFiltering, v -> c.fastTextureFiltering = v),
               toggle("latencyControl", c.latencyControl, v -> c.latencyControl = v),
               toggle("nativeCore", c.nativeCore, v -> c.nativeCore = v),
               toggle("fastRedstone", c.fastRedstone, v -> c.fastRedstone = v),
               toggle("rustWorldgen", c.rustWorldgen, v -> c.rustWorldgen = v),
               toggle("textureCache", c.textureCache, v -> c.textureCache = v),
               toggle("soundOptimiser", c.soundOptimiser, v -> c.soundOptimiser = v),
               toggle("autoTune", c.autoTune, v -> c.autoTune = v)
            }
         );
      this.list.addHeader(Component.translatable("thorium.options.header.culling"));
      this.list
         .addSmall(
            new OptionInstance[]{
               toggle("sectionOcclusion", c.sectionOcclusion, v -> c.sectionOcclusion = v),
               toggle("entityOcclusion", c.entityOcclusion, v -> c.entityOcclusion = v),
               toggle("entityFaceCulling", c.entityFaceCulling, v -> c.entityFaceCulling = v),
               slider("blockEntityDistance", 0, 256, c.blockEntityDistance, ThoriumOptionsScreen::blocksOrOff, v -> c.blockEntityDistance = v),
               slider("lodDistance", 0, 256, c.lodDistance, ThoriumOptionsScreen::blocksOrOff, v -> c.lodDistance = v),
               slider("detailDistance", 0, 256, c.detailDistance, ThoriumOptionsScreen::blocksOrOff, v -> c.detailDistance = v),
               slider("particleDistance", 0, 256, c.particleDistance, ThoriumOptionsScreen::blocksOrOff, v -> c.particleDistance = v),
               slider(
                  "entityLodPixels",
                  0,
                  8,
                  c.entityLodPixels,
                  v -> v == 0 ? Component.translatable("options.off") : Component.literal(v + " px"),
                  v -> c.entityLodPixels = v
               )
            }
         );
      this.list.addHeader(Component.translatable("thorium.options.header.other"));
      this.list
         .addSmall(
            new OptionInstance[]{
               slider(
                  "unfocusedFps",
                  0,
                  120,
                  c.unfocusedFps,
                  v -> v == 0 ? Component.translatable("options.off") : Component.literal(String.valueOf(v)),
                  v -> c.unfocusedFps = v
               ),
               toggle("noErrorContext", c.noErrorContext, v -> c.noErrorContext = v)
            }
         );
   }

   public void removed() {
      super.removed();
      ThoriumConfig.save();
   }
}
