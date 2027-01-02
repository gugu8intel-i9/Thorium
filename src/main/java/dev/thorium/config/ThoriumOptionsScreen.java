package dev.thorium.config;

import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.OptionInstance.IntRange;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

/** Thorium's settings among Minecraft's own. */
public final class ThoriumOptionsScreen extends OptionsSubScreen {
  private static final int MOST_BLOCKS = 256;
  private static final int MOST_PIXELS = 8;
  private static final int MOST_FPS = 120;

  /** Goes back to {@code lastScreen} when closed. */
  public ThoriumOptionsScreen(Screen lastScreen, Options options) {
    super(lastScreen, options, Component.translatable("thorium.options.title"));
  }

  private static OptionInstance<Boolean> toggle(
      String key, boolean value, Consumer<Boolean> setter) {
    return OptionInstance.createBoolean(
        "thorium.options." + key,
        OptionInstance.cachedConstantTooltip(
            Component.translatable("thorium.options." + key + ".tooltip")),
        value,
        setter::accept);
  }

  private record Scale(int max, IntFunction<Component> label) {}

  private static OptionInstance<Integer> slider(
      String key, Scale scale, int value, IntConsumer setter) {
    return new OptionInstance<>(
        "thorium.options." + key,
        OptionInstance.cachedConstantTooltip(
            Component.translatable("thorium.options." + key + ".tooltip")),
        (caption, v) ->
            Options.genericValueLabel(
                caption, v == 0 ? Component.translatable("options.off") : scale.label.apply(v)),
        new IntRange(0, scale.max),
        value,
        setter::accept);
  }

  @Override
  protected void addOptions() {
    this.addTerrain(ThoriumConfig.get());
    this.addCulling(ThoriumConfig.get());
    this.addOther(ThoriumConfig.get());
  }

  private void addTerrain(ThoriumConfig c) {
    this.list.addHeader(Component.translatable("thorium.options.header.terrain"));
    this.list.addSmall(
        toggle("terrainRenderer", c.terrainRenderer, v -> c.terrainRenderer = v),
        toggle("faceCulling", c.faceCulling, v -> c.faceCulling = v),
        toggle("smartLeaves", c.smartLeaves, v -> c.smartLeaves = v),
        toggle("gpuCulling", c.gpuCulling, v -> c.gpuCulling = v),
        toggle("fastTextureFiltering", c.fastTextureFiltering, v -> c.fastTextureFiltering = v),
        toggle("latencyControl", c.latencyControl, v -> c.latencyControl = v),
        toggle("nativeCore", c.nativeCore, v -> c.nativeCore = v),
        toggle("fastRedstone", c.fastRedstone, v -> c.fastRedstone = v),
        toggle("soundOptimiser", c.soundOptimiser, v -> c.soundOptimiser = v),
        toggle("autoTune", c.autoTune, v -> c.autoTune = v));
  }

  private void addCulling(ThoriumConfig c) {
    Scale blocks =
        new Scale(
            MOST_BLOCKS, v -> Component.translatable("thorium.options.blocks", new Object[] {v}));
    Scale pixels = new Scale(MOST_PIXELS, v -> Component.literal(v + " px"));
    this.list.addHeader(Component.translatable("thorium.options.header.culling"));
    this.list.addSmall(
        toggle("sectionOcclusion", c.sectionOcclusion, v -> c.sectionOcclusion = v),
        toggle("entityOcclusion", c.entityOcclusion, v -> c.entityOcclusion = v),
        toggle("entityFaceCulling", c.entityFaceCulling, v -> c.entityFaceCulling = v),
        slider(
            "blockEntityDistance", blocks, c.blockEntityDistance, v -> c.blockEntityDistance = v),
        slider("lodDistance", blocks, c.lodDistance, v -> c.lodDistance = v),
        slider("detailDistance", blocks, c.detailDistance, v -> c.detailDistance = v),
        slider("particleDistance", blocks, c.particleDistance, v -> c.particleDistance = v),
        slider("entityLodPixels", pixels, c.entityLodPixels, v -> c.entityLodPixels = v));
  }

  private void addOther(ThoriumConfig c) {
    Scale fps = new Scale(MOST_FPS, v -> Component.literal(String.valueOf(v)));
    this.list.addHeader(Component.translatable("thorium.options.header.other"));
    this.list.addSmall(
        slider("unfocusedFps", fps, c.unfocusedFps, v -> c.unfocusedFps = v),
        toggle("smoothFrames", c.smoothFrames, v -> c.smoothFrames = v),
        toggle("keepStillLand", c.keepStillLand, v -> c.keepStillLand = v),
        toggle("noErrorContext", c.noErrorContext, v -> c.noErrorContext = v));
  }

  @Override
  public void removed() {
    super.removed();
    ThoriumConfig.save();
  }
}
