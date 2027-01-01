package dev.thorium.gpu;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import net.minecraft.util.Util;
import net.minecraft.util.Util.OS;
import org.lwjgl.sdl.SDLVideo;

/** Asks the graphics driver not to check every call for mistakes. */
public final class UncheckedContext {
  private static boolean asked;

  private UncheckedContext() {}

  /** Before the window is made. macOS has no such thing. */
  public static void ask() {
    asked =
        ThoriumConfig.get().noErrorContext
            && Util.getPlatform() != OS.OSX
            && SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_NO_ERROR, 1);
  }

  /** The driver refused the window; true if that may be because of what was asked. */
  public static boolean takeBack() {
    if (!asked) {
      return false;
    }
    Thorium.LOGGER.info("This driver always checks for errors");
    asked = false;
    return SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_NO_ERROR, 0);
  }
}
