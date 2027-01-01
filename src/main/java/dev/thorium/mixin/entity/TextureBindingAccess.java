package dev.thorium.mixin.entity;

import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Minecraft keeps this class to itself; this reads where its texture is. */
@Mixin(targets = "net.minecraft.client.renderer.rendertype.RenderSetup$TextureBinding")
public interface TextureBindingAccess {
  /** Where the texture is. */
  @Accessor("location")
  Identifier thoriumLocation();
}
