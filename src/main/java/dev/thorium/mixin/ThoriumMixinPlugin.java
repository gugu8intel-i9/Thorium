package dev.thorium.mixin;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Leaves the terrain to Sodium when it is installed. */
public final class ThoriumMixinPlugin implements IMixinConfigPlugin {
  private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");

  @Override
  public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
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
