package dev.thorium.gpu;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.thorium.mixin.gl.GlBufferAccessor;
import dev.thorium.mixin.gl.GlTextureAccessor;
import org.jspecify.annotations.Nullable;

/** OpenGL names of Minecraft's textures and buffers, or -1 when they aren't OpenGL ones (the Vulkan backend). */
public final class GlIds {
   private GlIds() {
   }

   public static int texture(@Nullable GpuTexture texture) {
      return (Object)texture instanceof GlTextureAccessor gl ? gl.thorium$id() : -1;
   }

   public static int buffer(@Nullable GpuBuffer buffer) {
      return (Object)buffer instanceof GlBufferAccessor gl ? gl.thorium$handle() : -1;
   }
}
