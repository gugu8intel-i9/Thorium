package dev.thorium.render;

import dev.thorium.Thorium;
import dev.thorium.gpu.Gpu;
import dev.thorium.gpu.GpuBuffer;
import java.nio.ByteBuffer;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL31;

/** A buffer on the graphics card handed out in pieces; grows when it is full. */
final class GpuArena {
  private static final long LEAST_TEXELS = 65_536L;
  private static final int TEXEL_BYTES = 4 * Integer.BYTES;
  private static final int NOT_CLEARED = -1;

  /** It starts growing ahead of need when less than 3/20 are free. */
  private static final double FULL_SHARE = 0.85;

  /** Growing by less than this isn't worth the copying. */
  private static final double LEAST_GROWTH = 1.05;

  private final String name;
  private final int unitBytes;
  private final RangeAllocator allocator;

  /** Null when it only keeps the books for a buffer with other contents. */
  private final @Nullable GpuBuffer buffer;

  private int clearWord = NOT_CLEARED;
  private boolean limitWarned;

  /** Size of the bigger buffer this arena is moving to a piece at a time, or 0. */
  private long growingTo;

  /** {@code textureFormat} is 0 when no shader reads it as a texture. */
  GpuArena(String name, int unitBytes, long units, int textureFormat) {
    this(name, unitBytes, units, new GpuBuffer(units * unitBytes, textureFormat));
  }

  private GpuArena(String name, int unitBytes, long units, @Nullable GpuBuffer buffer) {
    this.name = name;
    this.unitBytes = unitBytes;
    this.allocator = new RangeAllocator(units);
    this.buffer = buffer;
  }

  /** One that only keeps track of what is free. */
  static GpuArena bookkeeping(String name, int unitBytes, long units) {
    return new GpuArena(name, unitBytes, units, null);
  }

  /** Writes this at the start of every unit that is not in use. */
  void keepCleared(int word) {
    this.clearWord = word;
    this.fill(0L, this.allocator.capacity());
  }

  private void fill(long offsetUnits, long units) {
    if (this.clearWord != NOT_CLEARED && units > 0L && this.buffer != null) {
      this.buffer.fill(offsetUnits, units, this.unitBytes, this.clearWord);
    }
  }

  int buffer() {
    return this.buffer == null ? 0 : this.buffer.name();
  }

  int texture() {
    return this.buffer == null ? 0 : this.buffer.texture();
  }

  long usedUnits() {
    return this.allocator.used();
  }

  long capacityUnits() {
    return this.allocator.capacity();
  }

  long capacityBytes() {
    return this.allocator.capacity() * this.unitBytes;
  }

  /** The size it has, or the one it is growing to. */
  long plannedUnits() {
    return Math.max(this.allocator.capacity(), this.growingTo);
  }

  /** Returns where there is room, growing up to {@code mostUnits} for it, or -1. */
  long allocate(long units, long mostUnits) {
    long offset = this.allocator.allocate(units);
    while (offset < 0L) {
      long current = this.allocator.capacity();
      long driverLimit = this.driverLimit();
      long limit = Math.min(driverLimit, mostUnits);
      if (current >= limit) {
        this.warnIfFull(current >= driverLimit);
        return -1L;
      }
      this.grow(Math.min(limit, Math.max(current + current / 4L, current + units)));
      offset = this.allocator.allocate(units);
    }
    return offset;
  }

  private void warnIfFull(boolean atDriverLimit) {
    if (atDriverLimit && !this.limitWarned) {
      this.limitWarned = true;
      long megabytes = this.capacityBytes() >> 20;
      Thorium.LOGGER.warn(
          "{} is full at the driver's texture buffer limit ({} MB); lower the render distance",
          this.name,
          megabytes);
    }
  }

  private long driverLimit() {
    if (this.buffer == null || !this.buffer.readAsTexture()) {
      return Long.MAX_VALUE;
    }
    int texels = Gpu.require().getIntegers(GL31.GL_MAX_TEXTURE_BUFFER_SIZE, 1)[0];
    return Math.max(Integer.toUnsignedLong(texels), LEAST_TEXELS) * TEXEL_BYTES / this.unitBytes;
  }

  void free(long offset, long units) {
    this.allocator.free(offset, units);
    this.fill(offset, units);
  }

  void ensureCapacityExact(long units) {
    if (units > this.allocator.capacity()) {
      this.grow(units);
    }
  }

  void ensureCapacity(long units) {
    if (units > this.allocator.capacity()) {
      this.grow(Math.max(units, this.allocator.capacity() * 2L));
    }
  }

  /**
   * Moves on to a bigger buffer without one long pause: grows ahead of need, copying at most {@code
   * stepBytes} a frame.
   */
  void growAhead(long neededUnits, long limitUnits, long stepBytes) {
    if (this.buffer == null) {
      return;
    }
    long current = this.allocator.capacity();
    if (this.growingTo > 0L) {
      if (this.buffer.growStep(stepBytes)) {
        this.allocator.grow(this.growingTo);
        this.growingTo = 0L;
      }
    } else if (neededUnits > current * FULL_SHARE) {
      long target = Math.min(current + current / 4L, limitUnits);
      if (target > current * LEAST_GROWTH) {
        this.buffer.beginGrowing(target * this.unitBytes);
        this.growingTo = target;
      }
    }
  }

  private void grow(long atLeast) {
    long oldUnits = this.allocator.capacity();
    long newUnits = Math.max(atLeast, this.growingTo);
    this.growingTo = 0L;
    if (this.buffer != null) {
      this.buffer.grow(oldUnits * this.unitBytes, newUnits * this.unitBytes);
    }
    this.allocator.grow(newUnits);
    this.fill(oldUnits, newUnits - oldUnits);
    long megabytes = this.capacityBytes() >> 20;
    Thorium.LOGGER.info("{} grew to {} MB", this.name, megabytes);
  }

  void upload(long offsetUnits, int[] data) {
    if (data.length != 0 && this.buffer != null) {
      this.buffer.upload(offsetUnits * this.unitBytes, data);
    }
  }

  void upload(long offsetUnits, ByteBuffer data) {
    if (this.buffer != null) {
      this.buffer.upload(offsetUnits * this.unitBytes, data);
    }
  }

  void uploadVertices(long offsetUnits, GpuBuffer.Quads quads) {
    if (this.buffer != null) {
      this.buffer.uploadVertices(offsetUnits * this.unitBytes, quads);
    }
  }
}
