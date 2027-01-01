package dev.thorium.render;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.gpu.Gpu;
import org.lwjgl.opengl.ATIMeminfo;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.NVXGPUMemoryInfo;

/** How much of the graphics card's memory terrain may use. */
final class VideoMemory {
  private static final long MEGABYTE = 1L << 20;
  private static final long KILOBYTE = 1L << 10;
  private static final long DEFAULT = 256 * MEGABYTE;
  private static final long LEAST = 32 * MEGABYTE;
  private static final int ATI_VALUES = 4;

  private VideoMemory() {}

  private record Budget(long bytes, String source) {}

  static long budget() {
    Budget budget = detect();
    long bytes = Math.max(budget.bytes, LEAST);
    long megabytes = bytes / MEGABYTE;
    Thorium.LOGGER.info("Thorium terrain VRAM budget: {} MB ({})", megabytes, budget.source);
    return bytes;
  }

  private static Budget detect() {
    int configured = ThoriumConfig.get().vramBudgetMegabytes;
    if (configured > 0) {
      return new Budget(configured * MEGABYTE, "config");
    }
    GLCapabilities caps = GL.getCapabilities();
    if (caps.GL_NVX_gpu_memory_info) {
      return new Budget(
          share(NVXGPUMemoryInfo.GL_GPU_MEMORY_INFO_DEDICATED_VIDMEM_NVX, 1),
          "40% of dedicated VRAM");
    }
    if (caps.GL_ATI_meminfo) {
      return new Budget(
          share(ATIMeminfo.GL_TEXTURE_FREE_MEMORY_ATI, ATI_VALUES), "40% of free VRAM");
    }
    return new Budget(DEFAULT, "default (driver doesn't report VRAM)");
  }

  private static long share(int query, int values) {
    long kilobytes = Integer.toUnsignedLong(Gpu.require().getIntegers(query, values)[0]);
    return kilobytes * KILOBYTE * 2 / 5;
  }
}
