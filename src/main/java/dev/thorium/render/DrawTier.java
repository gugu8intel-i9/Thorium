package dev.thorium.render;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

/** How terrain is drawn, by what the graphics card can do, best first. */
public enum DrawTier {
  A(0, "GPU culling, compute-generated draws"),
  B(1, "CPU culling, indirect multi-draw"),
  C(2, "CPU culling, multi-draw with base vertex (OpenGL 3.3 / macOS path)");

  private final int code;
  private final String description;

  DrawTier(int code, String description) {
    this.code = code;
    this.description = description;
  }

  /** What the Rust core calls it. */
  int code() {
    return this.code;
  }

  String description() {
    return this.description;
  }

  /** The best tier this computer can use, or the one the config asks for if that is no better. */
  static DrawTier choose() {
    GLCapabilities caps = GL.getCapabilities();
    DrawTier best = withoutCompute();
    if (caps.OpenGL43 && (caps.OpenGL46 || caps.GL_ARB_indirect_parameters)) {
      best = A;
    }
    DrawTier forced = forced();
    return forced != null && forced.compareTo(best) >= 0 ? forced : best;
  }

  static DrawTier withoutCompute() {
    GLCapabilities caps = GL.getCapabilities();
    return caps.OpenGL43 || caps.GL_ARB_multi_draw_indirect ? B : C;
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
