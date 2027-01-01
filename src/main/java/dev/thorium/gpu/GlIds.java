package dev.thorium.gpu;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.thorium.mixin.gl.GlBufferAccessor;
import dev.thorium.mixin.gl.GlTextureAccessor;
import org.jspecify.annotations.Nullable;

/**
 * OpenGL names of Minecraft's textures and buffers, or -1 when they aren't OpenGL ones (the Vulkan
 * backend).
 */
public final class GlIds {
  private GlIds() {}

  /** The OpenGL name, or 0 for none. */
  public static int texture(@Nullable GpuTexture texture) {
    return (Object) texture instanceof GlTextureAccessor gl ? gl.thoriumId() : -1;
  }

  /** The OpenGL name, or 0 for none. */
  public static int buffer(@Nullable GpuBuffer buffer) {
    return (Object) buffer instanceof GlBufferAccessor gl ? gl.thoriumHandle() : -1;
  }
}
