package dev.thorium.mixin.terrain;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Opens up what the world is drawn into. */
@Mixin(LevelRenderer.class)
public interface LevelRendererAccessor {
  /** The pictures this frame is drawn into. */
  @Accessor("targets")
  LevelTargetBundle thoriumTargets();
}
