package dev.thorium.mixin;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class ThoriumMixinPlugin implements IMixinConfigPlugin {
   private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");

   public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
      if (!SODIUM) {
         return true;
      } else {
         String name = mixinClassName.substring("dev.thorium.mixin.".length());
         return !name.startsWith("terrain.") && !name.startsWith("cull.Cloud") && !name.equals("cull.LevelExtractorTerrainMixin") && !name.equals("cull.ChunkLightMixin") && !name.equals("misc.VideoSettingsScreenMixin");
      }
   }

   public void onLoad(String mixinPackage) {
   }

   public String getRefMapperConfig() {
      return null;
   }

   public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
   }

   public List<String> getMixins() {
      return null;
   }

   public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
   }

   public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
   }
}
