package dev.thorium.install;

import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Locale;
import java.util.Properties;
import java.util.zip.ZipFile;
import javax.swing.JOptionPane;

/**
 * Runs when the jar is double-clicked: adds a "Thorium" entry to the normal Minecraft launcher,
 * with Fabric and Fabric API set up in a folder of its own. Written for old Java versions, which is
 * what a computer may have.
 */
public final class Installer {
  private static final String TITLE = "Thorium";
  private static final String[] LISTS = {
    "launcher_profiles.json", "launcher_profiles_microsoft_store.json"
  };
  private static final int TIMEOUT_MS = 30_000;
  private static final long GIGABYTE = 1L << 30;
  private final Properties versions = new Properties();
  private final Path minecraft;

  private Installer(Path minecraft) throws IOException {
    this.minecraft = minecraft;
    try (InputStream in = Installer.class.getResourceAsStream("/thorium-installer.properties")) {
      this.versions.load(in);
    }
  }

  /** With a folder as its argument it installs there without asking. */
  public static void main(String[] args) throws Exception {
    if (args.length == 1) {
      new Installer(Paths.get(args[0])).install();
      return;
    }
    try {
      Installer installer = new Installer(minecraftFolder());
      String question =
          "Add Thorium "
              + installer.versions.getProperty("version")
              + " to the Minecraft launcher?\n\n"
              + "It gets its own entry and folder. "
              + "Your other versions and worlds stay as they are.\n"
              + "Close the Minecraft launcher first.";
      if (JOptionPane.showConfirmDialog(null, question, TITLE, JOptionPane.OK_CANCEL_OPTION)
          == JOptionPane.OK_OPTION) {
        installer.install();
        JOptionPane.showMessageDialog(
            null,
            "Done. Open the Minecraft launcher, pick Thorium and press Play.",
            TITLE,
            JOptionPane.INFORMATION_MESSAGE);
      }
    } catch (IOException | RuntimeException e) {
      JOptionPane.showMessageDialog(
          null, "That didn't work: " + e.getMessage(), TITLE, JOptionPane.ERROR_MESSAGE);
    }
  }

  private static Path minecraftFolder() {
    String system = System.getProperty("os.name").toLowerCase(Locale.ROOT);
    Path home = Paths.get(System.getProperty("user.home"));
    if (system.contains("mac")) {
      return home.resolve("Library/Application Support/minecraft");
    }
    String appData = System.getenv("APPDATA");
    return system.contains("win") && appData != null
        ? Paths.get(appData, ".minecraft")
        : home.resolve(".minecraft");
  }

  private void install() throws IOException {
    if (!Files.exists(this.minecraft.resolve(LISTS[0]))
        && !Files.exists(this.minecraft.resolve(LISTS[1]))) {
      throw new IOException(
          "the Minecraft launcher wasn't found. Open it once, close it, then try again.");
    }
    Path own = this.minecraft.resolve("thorium");
    Path mods = Files.createDirectories(own.resolve("mods"));
    // Everything is fetched before anything that exists is touched.
    Path apiJar = Files.createTempFile(own, "fabric-api", ".jar");
    String versionId = this.fetchFabric(apiJar);
    this.replaceMods(mods, apiJar);
    // Start with the player's own keys, video settings and servers.
    for (String name : new String[] {"options.txt", "servers.dat"}) {
      if (Files.exists(this.minecraft.resolve(name)) && !Files.exists(own.resolve(name))) {
        Files.copy(this.minecraft.resolve(name), own.resolve(name));
      }
    }
    for (String name : LISTS) {
      Path list = this.minecraft.resolve(name);
      if (Files.exists(list)) {
        addEntry(list, versionId, own);
      }
    }
  }

  /** Returns what the launcher calls the version of Minecraft with Fabric. */
  private String fetchFabric(Path apiJar) throws IOException {
    String game = this.versions.getProperty("minecraft");
    String loader = this.versions.getProperty("loader");
    String api = this.versions.getProperty("fabricApi");
    String id = "fabric-loader-" + loader + "-" + game;
    Path version = Files.createDirectories(this.minecraft.resolve("versions").resolve(id));
    fetch(
        "https://meta.fabricmc.net/v2/versions/loader/" + game + "/" + loader + "/profile/json",
        version.resolve(id + ".json"));
    fetch(
        "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/"
            + api
            + "/fabric-api-"
            + api
            + ".jar",
        apiJar);
    new ZipFile(apiJar.toFile()).close(); // fails on anything but a whole jar
    return id;
  }

  private void replaceMods(Path mods, Path apiJar) throws IOException {
    Path self = self();
    removeOld(mods, self);
    String api = "fabric-api-" + this.versions.getProperty("fabricApi") + ".jar";
    Files.move(apiJar, mods.resolve(api), StandardCopyOption.REPLACE_EXISTING);
    Path target = mods.resolve("thorium-" + this.versions.getProperty("version") + ".jar");
    if (!target.equals(self)) {
      Files.copy(self, target, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  private static void addEntry(Path list, String versionId, Path own) throws IOException {
    String before = new String(Files.readAllBytes(list), StandardCharsets.UTF_8);
    String now = Instant.now().toString();
    String after =
        LauncherProfiles.with(
            before,
            "{\n      \"name\": \"Thorium\",\n      \"type\": \"custom\",\n"
                + "      \"icon\": \"Diamond_Block\",\n"
                + "      \"created\": "
                + quote(now)
                + ",\n      \"lastUsed\": "
                + quote(now)
                + ",\n      \"lastVersionId\": "
                + quote(versionId)
                + ",\n"
                + "      \"gameDir\": "
                + quote(own.toAbsolutePath().toString())
                + ",\n      \"javaArgs\": "
                + quote(javaArgs())
                + "\n    }");
    Files.copy(
        list,
        list.resolveSibling(list.getFileName() + ".before-thorium"),
        StandardCopyOption.REPLACE_EXISTING);
    Path written = Files.createTempFile(list.getParent(), "profiles", ".json");
    Files.write(written, after.getBytes(StandardCharsets.UTF_8));
    Files.move(written, list, StandardCopyOption.REPLACE_EXISTING);
  }

  private static String quote(String text) {
    return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
  }

  /** The settings Thorium was measured with; how much memory depends on the computer. */
  private static String javaArgs() {
    long memory = 8L * GIGABYTE;
    if (ManagementFactory.getOperatingSystemMXBean()
        instanceof com.sun.management.OperatingSystemMXBean) {
      memory =
          ((com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean())
              .getTotalPhysicalMemorySize();
    }
    // Computers report a little less than what is built in.
    long gigabytes = memory / GIGABYTE + 1L;
    String heap = "-Xmx2G";
    if (gigabytes >= 16L) {
      heap = "-Xmx4G -XX:+AlwaysPreTouch";
    } else if (gigabytes >= 8L) {
      heap = "-Xmx3G";
    }
    return heap + " -XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+UseStringDeduplication";
  }

  private static Path self() throws IOException {
    try {
      return Paths.get(Installer.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    } catch (java.net.URISyntaxException e) {
      throw new IOException("the Thorium file can't be read", e);
    }
  }

  private static void removeOld(Path mods, Path self) throws IOException {
    try (DirectoryStream<Path> old =
        Files.newDirectoryStream(mods, "{thorium-,fabric-api-}*.jar")) {
      for (Path jar : old) {
        if (!jar.equals(self)) {
          Files.delete(jar);
        }
      }
    }
  }

  private static void fetch(String address, Path target) throws IOException {
    HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
    connection.setConnectTimeout(TIMEOUT_MS);
    connection.setReadTimeout(TIMEOUT_MS);
    if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
      throw new IOException(
          "a download failed ("
              + connection.getResponseCode()
              + " from "
              + connection.getURL().getHost()
              + ")");
    }
    try (InputStream in = connection.getInputStream()) {
      Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
    }
  }
}
