package dev.thorium.nativebridge;

import net.minecraft.world.phys.Vec3;

/** What the core has to know of a frame before it starts on it. */
public record LandFrame(Vec3 camera, Limits limits, Style style, double budgetMs, long now) {
  static final int NUMBERS = 15;

  /**
   * How far to see in chunks, whether caves hide what is behind them, from how many blocks on
   * sections are simpler (0 for never), and whether hills hide what is behind them.
   */
  public record Limits(int distance, boolean caves, int simpler, boolean hills) {}

  /**
   * How draws are put together: runs of faces this far apart are joined (none if below 0), region
   * by region or not; and what is left out: faces turned away, small plants beyond a distance (0
   * for none), and what the fog hides.
   */
  public record Style(int gap, boolean regions, boolean faceCulling, int plants, FogEnds fog) {}

  /** How far away fog hides everything: the edge of the world, and weather or water. */
  public record FogEnds(float edge, float around) {
    public static final FogEnds NONE = new FogEnds(Float.MAX_VALUE, Float.MAX_VALUE);
  }

  double[] numbers() {
    return new double[] {
      this.camera.x,
      this.camera.y,
      this.camera.z,
      this.limits.distance,
      this.now,
      number(this.limits.caves),
      this.limits.simpler,
      number(this.limits.hills),
      this.budgetMs,
      this.style.gap,
      number(this.style.regions),
      number(this.style.faceCulling),
      this.style.plants,
      this.style.fog.edge,
      this.style.fog.around
    };
  }

  private static double number(boolean yes) {
    return yes ? 1.0 : 0.0;
  }
}
