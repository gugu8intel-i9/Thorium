package dev.thorium.gpu;

import dev.thorium.Thorium;
import dev.thorium.nativebridge.NativeLibrary;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/** The Rust core's terrain drawing. */
public final class TerrainDrawing {
  private final Gpu gpu = Gpu.require();
  private boolean failureLogged;

  /** The draws of a frame: the commands, and where each run of them ends. */
  public record DrawList(long address, int ints, MemorySegment segmentEnds, int segments) {}

  /** What the graphics card needs to cull by itself. */
  public static final class Candidates {
    private final int[] slots;
    private final int count;
    private final int slotCapacity;

    /** Shares the array with the caller. */
    public Candidates(int[] slots, int count, int slotCapacity) {
      this.slots = slots;
      this.count = count;
      this.slotCapacity = slotCapacity;
    }

    int[] slots() {
      return this.slots;
    }

    int count() {
      return this.count;
    }

    int slotCapacity() {
      return this.slotCapacity;
    }
  }

  /** Needs the graphics card to be ready. */
  public TerrainDrawing() {
    int result;
    result = NativeLibrary.call(() -> (int) GpuFunctions.TERRAIN_CREATE.invokeExact());
    if (result != 0) {
      throw new IllegalStateException(this.gpu.lastError());
    }
  }

  /** Memory for numbers the native core reads, kept for good. */
  public static MemorySegment ints(int count) {
    return Arena.global().allocate(ValueLayout.JAVA_INT, count);
  }

  /** Memory for numbers the native core reads, kept for good. */
  public static MemorySegment floats(int count) {
    return Arena.global().allocate(ValueLayout.JAVA_FLOAT, count);
  }

  /** Returns whether the graphics card can do the culling. */
  public boolean startCulling() {
    return NativeLibrary.call(() -> (int) GpuFunctions.TERRAIN_CREATE_CULLING.invokeExact()) == 0;
  }

  /** Hands over this frame's draws, which start at {@code address}. */
  public void uploadCommands(long address, int ints) {
    NativeLibrary.run(() -> {
      GpuFunctions.TERRAIN_UPLOAD_COMMANDS.invokeExact(MemorySegment.ofAddress(address), ints);
    });
  }

  /** Has the graphics card work out which of these show. */
  public void prepareCulling(Candidates candidates, float[] viewProjection, double[] camera) {
    NativeLibrary.run(() -> {
      GpuFunctions.TERRAIN_CULLING_PREPARE.invokeExact(
          MemorySegment.ofArray(candidates.slots),
          candidates.count,
          candidates.slotCapacity,
          MemorySegment.ofArray(viewProjection),
          MemorySegment.ofArray(camera));
    });
  }

  /** Draws everything in the list. */
  public void draw(MemorySegment ints, MemorySegment floats, DrawList list) {
    int result;
    result =
        NativeLibrary.call(() ->
            (int)
                GpuFunctions.TERRAIN_RENDER.invokeExact(
                    ints,
                    floats,
                    MemorySegment.ofAddress(list.address),
                    list.ints,
                    list.segmentEnds,
                    list.segments));
    if (result < 0 && !this.failureLogged) {
      this.failureLogged = true;
      String cause = this.gpu.lastError();
      Thorium.LOGGER.error("Couldn't draw the terrain: {}", cause);
    }
  }
}
