package dev.thorium.boot;

import com.mojang.datafixers.DSL.TypeReference;
import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;

/**
 * Brings files of older versions up to date, like Minecraft's own; but what that takes is only
 * built once an older file comes up, or the title screen is there.
 */
public final class LateDataFixer implements DataFixer {
  @Override
  public <T> Dynamic<T> update(TypeReference type, Dynamic<T> input, int version, int newVersion) {
    return version >= newVersion
        ? input
        : DataFixers.getDataFixer().update(type, input, version, newVersion);
  }

  @Override
  public Schema getSchema(int key) {
    return DataFixers.getDataFixer().getSchema(key);
  }

  /** Builds it in the background, for the list of worlds. */
  public static void prepare() {
    Thread.ofPlatform()
        .daemon()
        .name("Thorium data fixers")
        .start(() -> DataFixers.optimize(DataFixTypes.TYPES_FOR_LEVEL_LIST).join());
  }
}
