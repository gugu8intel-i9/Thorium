package dev.thorium.client.ui;

import dev.thorium.client.Setting;
import dev.thorium.client.Setting.Slider;
import dev.thorium.client.Setting.Slider.Link;
import dev.thorium.client.Setting.Slider.Range;
import dev.thorium.client.Setting.Slider.Words;
import dev.thorium.client.Setting.Toggle;
import dev.thorium.config.ThoriumConfig;
import java.util.List;

/** The speed settings people change most, kept in Thorium's own settings file. */
final class SpeedSettings {
  private static final String ALWAYS = "Always";
  private static final int FARTHEST = 256;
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
          distance(
              "Simpler far chunks from",
              48,
              "Never",
              new Link(() -> C.lodDistance, v -> C.lodDistance = v)),
          distance(
              "Grass and flowers up to",
              64,
              ALWAYS,
              new Link(() -> C.detailDistance, v -> C.detailDistance = v)),
          distance(
              "Particles up to",
              48,
              ALWAYS,
              new Link(() -> C.particleDistance, v -> C.particleDistance = v)),
          new Slider(
              "FPS in the background",
              new Range(0, 120, 30),
              new Words("", "No limit"),
              new Link(() -> C.unfocusedFps, v -> C.unfocusedFps = v)));

  private SpeedSettings() {}

  private static Slider distance(String name, int initial, String zero, Link link) {
    return new Slider(name, new Range(0, FARTHEST, initial), new Words(" m", zero), link);
  }
}
