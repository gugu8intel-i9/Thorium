package dev.thorium.mixin.entity;

import java.util.Map;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The textures a kind of model is drawn with. */
@Mixin(RenderSetup.class)
public interface RenderSetupAccess {
  /** By name in the shader; each is a {@link TextureBindingAccess}. */
  @Accessor("textures")
  Map<String, ?> thoriumTextures();
}
