package dev.thorium.mixin.gl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 26.4 keeps its OpenGL texture class package-private; this reads the GL name. */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlTexture")
public interface GlTextureAccessor {
  /** The texture's OpenGL name. */
  @Accessor("id")
  int thoriumId();
}
