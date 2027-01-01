package dev.thorium.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import dev.thorium.Thorium;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;

/** Named sets of client settings, one file each, and which one is in use. */
public final class Profiles {
  public static final String DEFAULT = "Default";
  private static final int MAX_NAME = 24;
  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
  private static final Path FOLDER =
      FabricLoader.getInstance().getConfigDir().resolve("thorium-client");
  private static final Path PROFILES = FOLDER.resolve("profiles");
  private static final Path SHARED = FOLDER.resolve("client.json");
  private static final Shared shared = readShared();

  /** What stays the same whichever profile is used. */
  private static final class Shared {
    String profile = DEFAULT;
    int accent;
    boolean light;
    boolean blur = true;
    boolean welcomed;
  }

  private Profiles() {}

  private static Shared readShared() {
    Shared read = null;
    try {
      read = Files.exists(SHARED) ? GSON.fromJson(Files.readString(SHARED), Shared.class) : null;
    } catch (IOException | JsonParseException e) {
      Thorium.LOGGER.warn("Could not read {}, using defaults", SHARED, e);
    }
    if (read == null) {
      read = new Shared();
    }
    if (read.profile == null || clean(read.profile).isEmpty()) {
      read.profile = DEFAULT;
    }
    return read;
  }

  /** The profile in use. */
  public static String current() {
    return shared.profile;
  }

  /** The colour of whatever is switched on. */
  public static int accent() {
    return shared.accent;
  }

  /** Whether the menu is light instead of dark. */
  public static boolean light() {
    return shared.light;
  }

  /** Whether glass shows a blurred picture of what is behind it. */
  public static boolean blur() {
    return shared.blur;
  }

  public static void setBlur(boolean blur) {
    shared.blur = blur;
  }

  /** Changes the menu's colours. */
  public static void setTheme(int accent, boolean light) {
    shared.accent = accent;
    shared.light = light;
  }

  /** True the first time only. */
  static boolean welcome() {
    if (shared.welcomed) {
      return false;
    }
    shared.welcomed = true;
    save();
    return true;
  }

  /** Every profile there is. */
  public static List<String> names() {
    try (Stream<Path> files = Files.list(PROFILES)) {
      return files
          .map(f -> PROFILES.relativize(f).toString())
          .filter(f -> f.endsWith(".json"))
          .map(f -> f.substring(0, f.length() - 5))
          .sorted()
          .toList();
    } catch (IOException e) {
      return List.of(shared.profile);
    }
  }

  /** Only what is safe in a file name on every system. */
  private static String clean(String name) {
    String cleaned = name.replaceAll("[^A-Za-z0-9 _-]", "").strip();
    return cleaned.substring(0, Math.min(cleaned.length(), MAX_NAME)).strip();
  }

  private static Path file(String name) {
    return PROFILES.resolve(clean(name) + ".json");
  }

  static void load() {
    Path file = file(shared.profile);
    JsonObject json = null;
    try {
      json = Files.exists(file) ? GSON.fromJson(Files.readString(file), JsonObject.class) : null;
    } catch (IOException | JsonParseException e) {
      Thorium.LOGGER.warn("Could not read profile {}, using defaults", file, e);
      keepBroken(file);
    }
    for (Feature feature : ThoriumClient.features()) {
      feature.reset();
      if (json != null && json.get(feature.id) instanceof JsonObject saved) {
        feature.load(saved);
      }
    }
    ThoriumClient.changed();
  }

  private static void keepBroken(Path file) {
    try {
      Files.move(
          file,
          file.resolveSibling(file.getFileName() + ".broken"),
          java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException e) {
      Thorium.LOGGER.warn("Could not set {} aside", file, e);
    }
  }

  /** Writes the profile in use to disk. */
  public static void save() {
    JsonObject json = new JsonObject();
    for (Feature feature : ThoriumClient.features()) {
      json.add(feature.id, feature.save());
    }
    try {
      Files.createDirectories(PROFILES);
      Files.writeString(file(shared.profile), GSON.toJson(json));
      Files.writeString(SHARED, GSON.toJson(shared));
    } catch (IOException e) {
      Thorium.LOGGER.warn("Could not save the client settings", e);
    }
  }

  /** Changes to another profile, or starts a new one. */
  public static void use(String name) {
    save();
    shared.profile = name;
    load();
    save();
  }

  /**
   * A copy of the current settings under a new name, which is then used. False if the name can't be
   * used.
   */
  public static boolean create(String name) {
    String cleaned = clean(name);
    if (cleaned.isEmpty() || names().stream().anyMatch(cleaned::equalsIgnoreCase)) {
      return false;
    }
    save();
    shared.profile = cleaned;
    save();
    return true;
  }

  /** The one in use can't be deleted. */
  public static void delete(String name) {
    if (!name.equals(shared.profile)) {
      try {
        Files.deleteIfExists(file(name));
      } catch (IOException e) {
        Thorium.LOGGER.warn("Could not delete profile {}", name, e);
      }
    }
  }
}
