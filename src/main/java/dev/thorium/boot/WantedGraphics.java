package dev.thorium.boot;

import dev.thorium.Thorium;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** What the player chose to draw with, known before Minecraft reads its options. */
public final class WantedGraphics {
  private static final String OPENGL = "preferredGraphicsBackend:\"opengl\"";

  private WantedGraphics() {}

  /** Whether that is OpenGL. */
  public static boolean openGl() {
    Path options = FabricLoader.getInstance().getGameDir().resolve("options.txt");
    try {
      return Files.readAllLines(options, StandardCharsets.UTF_8).contains(OPENGL);
    } catch (NoSuchFileException _) {
      return false; // the first start
    } catch (IOException e) {
      Thorium.LOGGER.warn("Could not read the options", e);
      return false;
    }
  }
}
