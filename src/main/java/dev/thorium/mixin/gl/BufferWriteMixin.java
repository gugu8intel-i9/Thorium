package dev.thorium.mixin.gl;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL33C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Small settings blocks (camera, fog, time) are rewritten whole every frame. Writing into one the
 * graphics card still reads from can make older drivers wait for the last frame; handing over a
 * fresh block never does.
 */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder")
class BufferWriteMixin {
  @Unique private static final long THORIUM_SMALL = 1024L;

  @Inject(method = "writeToBuffer", at = @At("HEAD"), cancellable = true)
  void thoriumFreshBlock(GpuBufferSlice slice, ByteBuffer data, CallbackInfo ci) {
    if (slice.offset() == 0L
        && slice.buffer().size() <= THORIUM_SMALL
        && data.remaining() == slice.buffer().size()
        && (slice.buffer().usage() & GpuBuffer.USAGE_UNIFORM) != 0
        && !slice.buffer().isClosed()
        && !GL.getCapabilities().GL_ARB_buffer_storage) {
      GL33C.glBindBuffer(
          GL33C.GL_COPY_WRITE_BUFFER, ((GlBufferAccessor) slice.buffer()).thoriumHandle());
      GL33C.glBufferData(GL33C.GL_COPY_WRITE_BUFFER, data, GL33C.GL_DYNAMIC_DRAW);
      GL33C.glBindBuffer(GL33C.GL_COPY_WRITE_BUFFER, 0);
      ci.cancel();
    }
  }
}
