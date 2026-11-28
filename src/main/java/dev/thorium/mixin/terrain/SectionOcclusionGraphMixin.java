package dev.thorium.mixin.terrain;

import dev.thorium.world.ThoriumWorld;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({SectionOcclusionGraph.class})
public class SectionOcclusionGraphMixin {
   @Inject(
      method = {"update", "addSectionsInFrustum"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$disabled(CallbackInfo ci) {
      if (ThoriumWorld.INSTANCE.isActive()) {
         ci.cancel();
      }
   }
}
