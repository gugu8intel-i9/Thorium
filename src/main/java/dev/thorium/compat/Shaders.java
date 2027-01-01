package dev.thorium.compat;

import dev.thorium.Thorium;
import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/** What other mods that draw the world are doing. */
public final class Shaders {
  private static final String IRIS_API = "net.irisshaders.iris.api.v0.IrisApi";
  static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");
  public static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");
  private static final @Nullable Object API = api();
  private static final @Nullable Method SHADOW_PASS = question("isRenderingShadowPass");
  private static final @Nullable Method PACK_IN_USE = question("isShaderPackInUse");

  private Shaders() {}

  /** Yes, too, when Iris can't be asked. */
  public static boolean inShadowPass() {
    return ask(SHADOW_PASS);
  }

  /** Yes, too, when Iris can't be asked. */
  static boolean packInUse() {
    return ask(PACK_IN_USE);
  }

  private static boolean ask(@Nullable Method question) {
    if (question == null) {
      return IRIS;
    }
    try {
      return (boolean) question.invoke(API);
    } catch (ReflectiveOperationException e) {
      Thorium.LOGGER.debug("Iris gave no answer", e);
      return true;
    }
  }

  private static @Nullable Object api() {
    if (!IRIS) {
      return null;
    }
    try {
      return Class.forName(IRIS_API).getMethod("getInstance").invoke(null);
    } catch (ReflectiveOperationException | LinkageError e) {
      Thorium.LOGGER.warn("This version of Iris is not known", e);
      return null;
    }
  }

  private static @Nullable Method question(String name) {
    if (API == null) {
      return null;
    }
    try {
      return Class.forName(IRIS_API).getMethod(name);
    } catch (ReflectiveOperationException | LinkageError e) {
      Thorium.LOGGER.warn("This version of Iris is not known", e);
      return null;
    }
  }
}
