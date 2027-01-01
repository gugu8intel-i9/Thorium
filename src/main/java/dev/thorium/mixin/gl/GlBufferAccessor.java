package dev.thorium.mixin.gl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 26.4 keeps its OpenGL buffer class package-private; this reads the GL name. */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlBuffer")
public interface GlBufferAccessor {
  /** The buffer's OpenGL name. */
  @Accessor("handle")
  int thoriumHandle();
}
