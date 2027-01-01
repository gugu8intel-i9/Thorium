package dev.thorium.gpu;

import dev.thorium.nativebridge.NativeLibrary;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

/** A growing buffer on the graphics card, which the Rust core looks after. */
public final class GpuBuffer {
  private final int handle;
  private final boolean readAsTexture;

  /** {@code textureFormat}: how shaders read it as a texture, or 0 if they don't. */
  public GpuBuffer(long bytes, int textureFormat) {
    Gpu.require();
    this.readAsTexture = textureFormat != 0;
    try {
      this.handle = (int) GpuFunctions.ARENA_CREATE.invokeExact(bytes, textureFormat);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  /** A section's quads in memory, and what is needed to make plain vertices of them. */
  public static final class Quads {
    private final ByteBuffer data;
    private final Shape shape;
    private final int[] origin;
    private final float[] materials;

    /** What kind of quads, and how many units of them. */
    public record Shape(int kind, long units) {}

    public Quads(ByteBuffer data, Shape shape, int[] origin, float[] materials) {
      this.data = data;
      this.shape = shape;
      this.origin = origin;
      this.materials = materials;
    }

    public ByteBuffer data() {
      return this.data;
    }

    public int kind() {
      return this.shape.kind;
    }

    public long units() {
      return this.shape.units;
    }

    public int[] origin() {
      return this.origin;
    }

    public float[] materials() {
      return this.materials;
    }
  }

  public boolean readAsTexture() {
    return this.readAsTexture;
  }

  /** Its GL name. */
  public int name() {
    try {
      return (int) GpuFunctions.ARENA_BUFFER.invokeExact(this.handle);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  /** GL name of the texture that reads it. */
  public int texture() {
    try {
      return (int) GpuFunctions.ARENA_TEXTURE.invokeExact(this.handle);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void grow(long oldBytes, long newBytes) {
    try {
      GpuFunctions.ARENA_GROW.invokeExact(this.handle, oldBytes, newBytes);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void beginGrowing(long newBytes) {
    try {
      GpuFunctions.ARENA_GROW_BEGIN.invokeExact(this.handle, newBytes);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  /** Copies up to {@code mostBytes} more into the bigger buffer; true once it has taken over. */
  public boolean growStep(long mostBytes) {
    try {
      return (int) GpuFunctions.ARENA_GROW_STEP.invokeExact(this.handle, mostBytes) != 0;
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  /** Writes {@code word} at the start of each unit. */
  public void fill(long firstUnit, long units, int unitBytes, int word) {
    try {
      GpuFunctions.ARENA_FILL.invokeExact(this.handle, firstUnit, units, unitBytes, word);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void upload(long byteOffset, int[] data) {
    try {
      GpuFunctions.ARENA_UPLOAD_HEAP.invokeExact(
          this.handle, byteOffset, MemorySegment.ofArray(data), (long) data.length * Integer.BYTES);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  public void upload(long byteOffset, ByteBuffer data) {
    try {
      GpuFunctions.ARENA_UPLOAD.invokeExact(
          this.handle,
          byteOffset,
          MemorySegment.ofAddress(MemoryUtil.memAddress(data)),
          (long) data.remaining());
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }

  /** Uploads quads as plain vertices. */
  public void uploadVertices(long byteOffset, Quads quads) {
    try {
      GpuFunctions.MIRROR_UPLOAD.invokeExact(
          this.handle,
          byteOffset,
          quads.shape.kind,
          MemorySegment.ofAddress(MemoryUtil.memAddress(quads.data)),
          quads.shape.units,
          MemorySegment.ofArray(quads.origin),
          MemorySegment.ofArray(quads.materials),
          quads.materials.length);
    } catch (Throwable e) {
      throw NativeLibrary.failure(e);
    }
  }
}
