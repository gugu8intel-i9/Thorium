package dev.thorium.mixin;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Leaves the terrain to Sodium when it is installed. */
public final class ThoriumMixinPlugin implements IMixinConfigPlugin {
  private static final Set<String> SHAPES =
      Set.of("dev.thorium.mixin.boot.SolidDebuggerMixin", "dev.thorium.mixin.boot.BootstrapMixin");
  private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");

  /** These mods change how the shapes of blocks are kept, for one thread only. */
  private static final boolean OTHER_SHAPES =
      Stream.of("ferritecore", "modernfix", "lithium")
          .anyMatch(FabricLoader.getInstance()::isModLoaded);

  @Override
  public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
    if (OTHER_SHAPES && SHAPES.contains(mixinClassName)) {
      return false;
    }
    if (!SODIUM) {
      return true;
    }

    String name = mixinClassName.substring("dev.thorium.mixin.".length());
    return !name.startsWith("terrain.")
        && !name.startsWith("cull.Cloud")
        && !name.startsWith("entity.Model")
        && !"cull.LevelExtractorTerrainMixin".equals(name)
        && !"cull.ChunkLightMixin".equals(name)
        && !"misc.VideoSettingsScreenMixin".equals(name);
  }

  @Override
  public void onLoad(String mixinPackage) {
    // Nothing to prepare.
  }

  @Override
  public String getRefMapperConfig() {
    return null;
  }

  @Override
  public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    // All targets are fine.
  }

  @Override
  public List<String> getMixins() {
    return List.of();
  }

  @Override
  public void preApply(
      String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    // The mixins do everything.
  }

  @Override
  public void postApply(
      String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    // The mixins do everything.
  }
}
