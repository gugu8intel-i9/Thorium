package dev.thorium.render;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import java.util.IdentityHashMap;
import java.util.Map;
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

   public static synchronized void forget(GpuBuffer buffer) {
      LAST.remove(buffer);
   }
}
