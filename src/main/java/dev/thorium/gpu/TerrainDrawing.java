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

    public Candidates(int[] slots, int count, int slotCapacity) {
      this.slots = slots;
      this.count = count;
      this.slotCapacity = slotCapacity;
    }

    public int[] slots() {
      return this.slots;
    }

    public int count() {
      return this.count;
    }

    public int slotCapacity() {
      return this.slotCapacity;
    }
  }

  public TerrainDrawing() {
    int result;
    try {
      result = (int) GpuFunctions.TERRAIN_CREATE.invokeExact();
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
    if (result != 0) {
      throw new IllegalStateException(this.gpu.lastError());
    }
  }

  public static MemorySegment ints(int count) {
    return Arena.global().allocate(ValueLayout.JAVA_INT, count);
  }

  public static MemorySegment floats(int count) {
    return Arena.global().allocate(ValueLayout.JAVA_FLOAT, count);
  }

  /** Returns whether the graphics card can do the culling. */
  public boolean startCulling() {
    try {
      return (int) GpuFunctions.TERRAIN_CREATE_CULLING.invokeExact() == 0;
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void uploadCommands(long address, int ints) {
    try {
      GpuFunctions.TERRAIN_UPLOAD_COMMANDS.invokeExact(MemorySegment.ofAddress(address), ints);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void prepareCulling(Candidates candidates, float[] viewProjection, double[] camera) {
    try {
      GpuFunctions.TERRAIN_CULLING_PREPARE.invokeExact(
          MemorySegment.ofArray(candidates.slots),
          candidates.count,
          candidates.slotCapacity,
          MemorySegment.ofArray(viewProjection),
          MemorySegment.ofArray(camera));
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void draw(MemorySegment ints, MemorySegment floats, DrawList list) {
    int result;
    try {
      result =
          (int)
              GpuFunctions.TERRAIN_RENDER.invokeExact(
                  ints,
                  floats,
                  MemorySegment.ofAddress(list.address),
                  list.ints,
                  list.segmentEnds,
                  list.segments);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
    if (result < 0 && !this.failureLogged) {
      this.failureLogged = true;
      Thorium.LOGGER.error("Couldn't draw the terrain: {}", this.gpu.lastError());
    }
  }
}
