package dev.thorium.cull;

import dev.thorium.misc.FramePart;
import dev.thorium.misc.GpuProfiler;
import dev.thorium.misc.PartCosts;
import dev.thorium.render.DrawTier;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.world.ThoriumWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.util.profiling.Profiler;

/** Takes the picture of what hides what, less often where that is slow. */
public final class OcclusionCapture {
  private static final double SLOW_MS = 0.75;
  private static final double VERY_SLOW_MS = 1.5;
  private static final double NEW_SHARE = 0.1;
  private static final double NANOS_PER_MS = 1.0E6;
  private double averageMs;
  private int frame;

  /** Called once the solid terrain has been drawn. */
  public void afterTerrain() {
    this.frame++;
    if (this.frame % this.interval() != 0 || PartCosts.skips(PartCosts.Part.HIDDEN)) {
      return;
    }
    Profiler.get().push("thorium_occlusion_capture");
    final long start = System.nanoTime();
    GpuProfiler.SECTIONS.begin(FramePart.DEPTH_COPY);
    HiZ.INSTANCE.capture(Minecraft.getInstance().gameRenderer.mainRenderTarget());
    GpuProfiler.SECTIONS.end();
    double ms = (System.nanoTime() - start) / NANOS_PER_MS;
    this.averageMs =
        this.averageMs == 0.0 ? ms : this.averageMs + (ms - this.averageMs) * NEW_SHARE;
    Profiler.get().pop();
  }

  private int interval() {
    if (this.averageMs > VERY_SLOW_MS) {
      return 3;
    }
    TerrainPipeline pipeline = ThoriumWorld.INSTANCE.pipeline();
    boolean oldCard = pipeline != null && pipeline.tier() == DrawTier.C;
    return oldCard || this.averageMs > SLOW_MS ? 2 : 1;
  }
}
