package dev.thorium.cull;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.gpu.GlIds;
import dev.thorium.gpu.Gpu;
import dev.thorium.nativebridge.Land;
import dev.thorium.nativebridge.NativeLibrary;
import dev.thorium.render.ProjectionCapture;
import dev.thorium.render.TerrainTuner;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/** Finds what is hidden behind terrain, from how deep the view was; the core does the work. */
public final class HiZ {
  public static final HiZ INSTANCE = new HiZ();
  private static final int MATRIX_FLOATS = 16;
  private static final int ENABLED = 1;
  private static final int ON_PROCESSOR = 2;
  private static final int COMPARING = 4;
  private static final int ZERO_TO_ONE = 8;

  private HiZ() {}

  /** Linked when first needed: only once the graphics card is ready. */
  private static final class Functions {
    private static final ValueLayout INT = ValueLayout.JAVA_INT;
    private static final ValueLayout ADDR = ValueLayout.ADDRESS;
    private static final MethodHandle BEGIN =
        NativeLibrary.link("thorium_occlusion_begin", FunctionDescriptor.ofVoid(ADDR, ADDR, INT));
    private static final MethodHandle HIDES =
        NativeLibrary.linkHeap("thorium_occlusion_hides", FunctionDescriptor.of(INT, ADDR));
    private static final MethodHandle CAPTURE =
        NativeLibrary.link("thorium_occlusion_capture", FunctionDescriptor.of(INT, INT, INT, INT));
    private static final MethodHandle RESET =
        NativeLibrary.link("thorium_occlusion_reset", FunctionDescriptor.ofVoid());
    private static final MemorySegment MATRIX = Land.memory(ValueLayout.JAVA_FLOAT, MATRIX_FLOATS);
    private static final MemorySegment CAMERA = Land.memory(ValueLayout.JAVA_DOUBLE, 3);
  }

  private static boolean enabled() {
    ThoriumConfig config = ThoriumConfig.get();
    return (config.sectionOcclusion || config.entityOcclusion) && config.occlusionPays;
  }

  private static int wishes() {
    return (enabled() ? ENABLED : 0)
        | (ThoriumConfig.get().rasterOcclusion ? ON_PROCESSOR : 0)
        | (TerrainTuner.INSTANCE.running() ? COMPARING : 0)
        | (RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? ZERO_TO_ONE : 0);
  }

  /** Takes this frame's view, and any picture that is ready. */
  public void beginFrame(CameraRenderState state) {
    if (Gpu.get() == null) {
      return;
    }
    float[] matrix =
        ProjectionCapture.viewProjection(state, new Matrix4f()).get(new float[MATRIX_FLOATS]);
    MemorySegment.copy(matrix, 0, Functions.MATRIX, ValueLayout.JAVA_FLOAT, 0L, MATRIX_FLOATS);
    double[] camera = {state.pos.x, state.pos.y, state.pos.z};
    MemorySegment.copy(camera, 0, Functions.CAMERA, ValueLayout.JAVA_DOUBLE, 0L, camera.length);
    NativeLibrary.run(() -> {
      Functions.BEGIN.invokeExact(Functions.MATRIX, Functions.CAMERA, wishes());
    });
  }

  boolean isOccluded(AABB box) {
    double[] corners = {box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ};
    return Gpu.get() != null
        && NativeLibrary.call(
                () -> (int) Functions.HIDES.invokeExact(MemorySegment.ofArray(corners)))
            != 0;
  }

  /** Starts over, for a new world. */
  public void reset() {
    if (Gpu.get() != null) {
      NativeLibrary.run(() -> {
        Functions.RESET.invokeExact();
      });
    }
  }

  /** Has the graphics card copy a small version of this frame's depths back. */
  public void capture(RenderTarget target) {
    Gpu gpu = Gpu.get();
    int depth = GlIds.texture(target.getDepthTexture());
    if (gpu == null || depth <= 0) {
      return;
    }
    int width = target.width;
    int height = target.height;
    int result =
        NativeLibrary.call(() -> (int) Functions.CAPTURE.invokeExact(depth, width, height));
    if (result < 0) {
      String cause = gpu.lastError();
      Thorium.LOGGER.error("Occlusion capture failed, occlusion culling disabled: {}", cause);
    }
  }
}
