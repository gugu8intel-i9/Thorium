package dev.thorium.misc;

/** The parts of a frame that are timed on the graphics card. */
public enum FramePart {
  OTHER(0, "other", ""),
  TERRAIN(1, "terrain", ""),
  WATER(3, "water/glass", ""),
  SKY(8, "sky", "sky"),
  CLOUDS(9, "clouds", "clouds"),
  WEATHER(10, "rain/border", "weather"),
  ENTITIES(11, "mobs/block entities", "renderSolidFeatures"),
  SEE_THROUGH_ENTITIES(12, "see-through entities", "renderTranslucentFeatures"),
  HAND(13, "hand", "hand"),
  HUD(14, "HUD", "gui"),
  DEPTH_COPY(15, "depth copy", ""),
  ON_TOP(16, "outlines/on top", "always_on_top"),
  CLEAR(17, "clear", "clear"),
  SCREEN_EFFECTS(18, "screen effects", "screenEffects");

  private final int label;
  private final String title;
  private final String section;

  FramePart(int label, String title, String section) {
    this.label = label;
    this.title = title;
    this.section = section;
  }

  /** The number the Rust core knows it by. */
  int label() {
    return this.label;
  }

  String title() {
    return this.title;
  }

  /** What Minecraft's own profiler calls it, if it does. */
  String section() {
    return this.section;
  }
}
