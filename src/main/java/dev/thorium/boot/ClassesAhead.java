package dev.thorium.boot;

import dev.thorium.Thorium;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.GZIPInputStream;

/** Loads the classes that Minecraft is about to need, on the cores it leaves idle. */
public final class ClassesAhead {
  private static final String LIST = "/assets/thorium/classes.gz";

  private ClassesAhead() {}

  /** Starts it. */
  public static void begin() {
    Thread.ofPlatform()
        .daemon()
        .name("Thorium classes")
        .start(() -> names().forEach(ClassesAhead::load));
  }

  private static List<String> names() {
    try (InputStream file = ClassesAhead.class.getResourceAsStream(LIST)) {
      if (file == null) {
        return List.of();
      }
      return new BufferedReader(
              new InputStreamReader(new GZIPInputStream(file), StandardCharsets.UTF_8))
          .lines()
          .toList();
    } catch (IOException e) {
      Thorium.LOGGER.warn("Could not read the list of classes", e);
      return List.of();
    }
  }

  private static void load(String name) {
    try {
      Class.forName(name, false, ClassesAhead.class.getClassLoader());
    } catch (ClassNotFoundException | LinkageError e) {
      Thorium.LOGGER.debug("Not loaded ahead", e);
    }
  }
}
