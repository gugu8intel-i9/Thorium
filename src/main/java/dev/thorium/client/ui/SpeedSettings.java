package dev.thorium.client.ui;

import dev.thorium.client.Setting;
import dev.thorium.client.Setting.Slider;
import dev.thorium.client.Setting.Toggle;
import dev.thorium.config.ThoriumConfig;
import java.util.List;

/** The speed settings people change most, kept in Thorium's own settings file. */
final class SpeedSettings {
  private static final ThoriumConfig C = ThoriumConfig.get();
  static final List<Setting> ALL =
      List.of(
          new Toggle(
              "Fast world drawing", true, () -> C.terrainRenderer, v -> C.terrainRenderer = v),
          new Toggle(
              "Skip what hills hide", true, () -> C.sectionOcclusion, v -> C.sectionOcclusion = v),
          new Toggle(
              "Skip hidden mobs and chests",
              true,
              () -> C.entityOcclusion,
              v -> C.entityOcclusion = v),
          new Toggle("Less input delay", true, () -> C.latencyControl, v -> C.latencyControl = v),
          new Slider(
              "Simpler far chunks from",
              0,
              256,
              48,
              " m",
              "Never",
              () -> C.lodDistance,
              v -> C.lodDistance = v),
          new Slider(
              "Grass and flowers up to",
              0,
              256,
              64,
              " m",
              "Always",
              () -> C.detailDistance,
              v -> C.detailDistance = v),
          new Slider(
              "Particles up to",
              0,
              256,
              48,
              " m",
              "Always",
              () -> C.particleDistance,
              v -> C.particleDistance = v),
          new Slider(
              "FPS in the background",
              0,
              120,
              30,
              "",
              "No limit",
              () -> C.unfocusedFps,
              v -> C.unfocusedFps = v));

  private SpeedSettings() {}
}
