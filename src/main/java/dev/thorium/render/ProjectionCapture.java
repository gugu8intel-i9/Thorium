package dev.thorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/** The last projection matrix Minecraft wrote into each projection buffer (view bobbing and all), kept on the CPU. */
public final class ProjectionCapture {
   private static final Map<GpuBuffer, Matrix4f> LAST = new IdentityHashMap<>();

   private ProjectionCapture() {
   }

   public static synchronized void written(GpuBuffer buffer, Matrix4f matrix) {
      LAST.computeIfAbsent(buffer, b -> new Matrix4f()).set(matrix);
   }

   @Nullable
   public static synchronized Matrix4f get(GpuBuffer buffer) {
      return LAST.get(buffer);
   }

   /**
    * The view this frame is really drawn with: the camera's own, plus walking sway, the tilt when hurt and the like.
    * Everything that decides what can be left out has to use this one.
    */
   public static Matrix4f viewProjection(CameraRenderState camera, Matrix4f into) {
      GpuBufferSlice slice = RenderSystem.getProjectionMatrixBuffer();
      Matrix4f drawn = slice == null ? null : get(slice.buffer());
      return into.set(drawn != null ? drawn : camera.projectionMatrix).mul(camera.viewRotationMatrix);
   }

   public static synchronized void forget(GpuBuffer buffer) {
      LAST.remove(buffer);
   }
}
