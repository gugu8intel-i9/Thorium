package dev.thorium.cull;

import dev.thorium.nativebridge.NativeCore;
import dev.thorium.nativebridge.NativeLibrary;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.ByteBuffer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.CloudRenderer.TextureData;

/** Has the core build the clouds from larger faces, and only those near the view. */
public final class Clouds {
  /** Cell / 2 (x, z), direction and flags, size in cells (x, z); read by thorium:core/clouds. */
  public static final int FACE_BYTES = 5;

  private static final int DOWN = 0;
  private static final int UP = 1;
  private static final int TOP_COLOUR = 32;
  private static final double HALF = 0.5;

  private Clouds() {}

  /** Linked when first needed: without the core, Minecraft's own clouds stay. */
  private static final class Functions {
    private static final ValueLayout INT = ValueLayout.JAVA_INT;
    private static final ValueLayout DOUBLE = ValueLayout.JAVA_DOUBLE;
    private static final ValueLayout ADDR = ValueLayout.ADDRESS;
    private static final MethodHandle FOLLOW =
        NativeLibrary.link(
            "thorium_clouds_follow",
            FunctionDescriptor.of(INT, DOUBLE, DOUBLE, DOUBLE, DOUBLE, DOUBLE));
    private static final MethodHandle MAY_SHOW =
        NativeLibrary.link("thorium_clouds_may_show", FunctionDescriptor.of(INT, INT, INT));
    private static final MethodHandle BUILD =
        NativeLibrary.linkHeap(
            "thorium_clouds_build", FunctionDescriptor.of(INT, ADDR, ADDR, ADDR));
  }

  /** What the camera sees of the clouds' thickness: none when they are flat. */
  public enum Seen {
    FLAT(DOWN | TOP_COLOUR),
    FROM_ABOVE(UP),
    FROM_BELOW(DOWN);

    private final int face;

    Seen(int face) {
      this.face = face;
    }
  }

  /** The cell the camera is in, how many cells around it to draw, and how it sees them. */
  public record Spot(int x, int z, int radius, Seen seen) {}

  /** Follows the camera; true when the clouds must be gathered again. */
  public static boolean follow(float relativeBottomY) {
    if (NativeCore.get() == null) {
      return false;
    }
    Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
    double width = Minecraft.getInstance().getWindow().getWidth();
    double aspect = width / Math.max(1, Minecraft.getInstance().getWindow().getHeight());
    double tan = Math.tan(Math.toRadians(camera.getFov()) * HALF);
    double halfAngle = Math.atan(tan * Math.sqrt(1.0 + aspect * aspect));
    double x = camera.forwardVector().x();
    double y = camera.forwardVector().y();
    double z = camera.forwardVector().z();
    double bottom = relativeBottomY;
    return NativeLibrary.call(() -> (int) Functions.FOLLOW.invokeExact(x, y, z, bottom, halfAngle))
        != 0;
  }

  /** Whether a cell of cloud could be in view. */
  public static boolean mayShow(int cellX, int cellZ) {
    return NativeCore.get() == null
        || NativeLibrary.call(() -> (int) Functions.MAY_SHOW.invokeExact(cellX, cellZ)) != 0;
  }

  /** For views from above or below; returns false if Minecraft has to build them. */
  public static boolean build(ByteBuffer faces, TextureData clouds, Spot spot) {
    if (NativeCore.get() == null) {
      return false;
    }
    int[] numbers = {
      clouds.width(),
      clouds.height(),
      spot.x,
      spot.z,
      spot.radius,
      spot.seen.face,
      spot.seen == Seen.FLAT ? 0 : 1,
      faces.remaining()
    };
    int written =
        NativeLibrary.call(() ->
            (int)
                Functions.BUILD.invokeExact(
                    MemorySegment.ofArray(clouds.cells()),
                    MemorySegment.ofArray(numbers),
                    MemorySegment.ofBuffer(faces)));
    faces.position(faces.position() + written);
    return true;
  }
}
