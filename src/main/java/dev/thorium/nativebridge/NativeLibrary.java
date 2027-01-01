package dev.thorium.nativebridge;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.zip.CRC32C;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The Rust library. Keep linked functions in static final fields, so that calls to them are direct.
 */
public final class NativeLibrary {
  private static final SymbolLookup SYMBOLS = open();

  private NativeLibrary() {}

  @SuppressWarnings("restricted") // calling native code is always a restricted method
  public static MethodHandle link(String name, FunctionDescriptor type) {
    return Linker.nativeLinker().downcallHandle(SYMBOLS.findOrThrow(name), type);
  }

  /** For short functions that are given Java arrays. */
  @SuppressWarnings("restricted") // calling native code is always a restricted method
  public static MethodHandle linkHeap(String name, FunctionDescriptor type) {
    return Linker.nativeLinker()
        .downcallHandle(SYMBOLS.findOrThrow(name), type, Linker.Option.critical(true));
  }

  /** Native functions declare Throwable but only fail if linked wrongly. */
  public static IllegalStateException failure(Throwable cause) {
    return new IllegalStateException("native call failed", cause);
  }

  static String platform() {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    String arch =
        switch (System.getProperty("os.arch", "").toLowerCase(Locale.ROOT)) {
          case "amd64", "x86_64" -> "x86_64";
          case "aarch64", "arm64" -> "aarch64";
          case String other -> other;
        };
    if (os.contains("mac")) {
      return "macos-" + arch + "/libthorium_native.dylib";
    }
    return os.contains("win")
        ? "windows-" + arch + "/thorium_native.dll"
        : "linux-" + arch + "/libthorium_native.so";
  }

  @SuppressWarnings("restricted") // loading native code is always a restricted method
  private static SymbolLookup open() {
    String resource = "natives/" + platform();
    try (InputStream in = NativeLibrary.class.getClassLoader().getResourceAsStream(resource)) {
      if (in == null) {
        throw new FileNotFoundException("not built for this platform: " + resource);
      }
      return SymbolLookup.libraryLookup(
          unpack(in.readAllBytes(), resource.substring(resource.lastIndexOf('/') + 1)),
          Arena.global());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Path unpack(byte[] library, String name) throws IOException {
    CRC32C checksum = new CRC32C();
    checksum.update(library);
    Path folder = FabricLoader.getInstance().getConfigDir().resolve("thorium-native");
    Files.createDirectories(folder);
    Path file = folder.resolve(Long.toHexString(checksum.getValue()) + "-" + name);
    if (!Files.exists(file) || Files.size(file) != library.length) {
      Path partial = Files.createTempFile(folder, "thorium", ".tmp");
      Files.write(partial, library);
      Files.move(
          partial, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
    return file;
  }
}
