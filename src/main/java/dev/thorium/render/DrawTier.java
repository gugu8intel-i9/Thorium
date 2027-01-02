package dev.thorium.render;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

/** How terrain is drawn, by what the graphics card can do, best first. */
public enum DrawTier {
  B("CPU culling, indirect multi-draw"),
  C("CPU culling, multi-draw with base vertex (OpenGL 3.3 / macOS path)");

  private final String description;

  DrawTier(String description) {
    this.description = description;
  }

  String description() {
    return this.description;
  }

  /** The best tier this computer can use, or the one the config asks for if that is no better. */
  static DrawTier choose() {
    GLCapabilities caps = GL.getCapabilities();
    DrawTier best = caps.OpenGL43 || caps.GL_ARB_multi_draw_indirect ? B : C;
    DrawTier forced = forced();
    return forced != null && forced.compareTo(best) >= 0 ? forced : best;
  }

  @Nullable
  private static DrawTier forced() {
    String value = System.getProperty("thorium.forceTier", ThoriumConfig.get().forceTier);
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return valueOf(value.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      Thorium.LOGGER.warn("Unknown thorium.forceTier '{}', ignoring", value);
      return null;
    }
  }
}
