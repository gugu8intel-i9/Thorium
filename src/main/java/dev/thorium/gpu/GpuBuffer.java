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
    this.handle =
        NativeLibrary.call(() -> (int) GpuFunctions.ARENA_CREATE.invokeExact(bytes, textureFormat));
  }

  /** A section's quads in memory, and what is needed to make plain vertices of them. */
  public static final class Quads {
    private final ByteBuffer data;
    private final Shape shape;
    private final int[] origin;
    private final float[] materials;

    /** What kind of quads, and how many units of them. */
    public record Shape(int kind, long units) {}

    /** Shares everything with the caller. */
    public Quads(ByteBuffer data, Shape shape, int[] origin, float[] materials) {
      this.data = data;
      this.shape = shape;
      this.origin = origin;
      this.materials = materials;
    }

    ByteBuffer data() {
      return this.data;
    }

    int kind() {
      return this.shape.kind;
    }

    long units() {
      return this.shape.units;
    }

    int[] origin() {
      return this.origin;
    }

    float[] materials() {
      return this.materials;
    }
  }

  /** Whether shaders read it as a texture. */
  public boolean readAsTexture() {
    return this.readAsTexture;
  }

  /** Its GL name. */
  public int name() {
    return NativeLibrary.call(() -> (int) GpuFunctions.ARENA_BUFFER.invokeExact(this.handle));
  }

  /** GL name of the texture that reads it. */
  public int texture() {
    return NativeLibrary.call(() -> (int) GpuFunctions.ARENA_TEXTURE.invokeExact(this.handle));
  }

  /** Makes it bigger at once and keeps what is in it. */
  public void grow(long oldBytes, long newBytes) {
    NativeLibrary.run(() -> {
      GpuFunctions.ARENA_GROW.invokeExact(this.handle, oldBytes, newBytes);
    });
  }

  /** Starts making it bigger; {@link #growStep} does the copying. */
  public void beginGrowing(long newBytes) {
    NativeLibrary.run(() -> {
      GpuFunctions.ARENA_GROW_BEGIN.invokeExact(this.handle, newBytes);
    });
  }

  /** Copies up to {@code mostBytes} more into the bigger buffer; true once it has taken over. */
  public boolean growStep(long mostBytes) {
    return NativeLibrary.call(
            () -> (int) GpuFunctions.ARENA_GROW_STEP.invokeExact(this.handle, mostBytes))
        != 0;
  }

  /** Writes {@code word} at the start of each unit. */
  public void fill(long firstUnit, long units, int unitBytes, int word) {
    NativeLibrary.run(() -> {
      GpuFunctions.ARENA_FILL.invokeExact(this.handle, firstUnit, units, unitBytes, word);
    });
  }

  /** Writes into the buffer. */
  public void upload(long byteOffset, int[] data) {
    NativeLibrary.run(() -> {
      GpuFunctions.ARENA_UPLOAD_HEAP.invokeExact(
          this.handle, byteOffset, MemorySegment.ofArray(data), (long) data.length * Integer.BYTES);
    });
  }

  /** Writes into the buffer. */
  public void upload(long byteOffset, ByteBuffer data) {
    NativeLibrary.run(() -> {
      GpuFunctions.ARENA_UPLOAD.invokeExact(
          this.handle,
          byteOffset,
          MemorySegment.ofAddress(MemoryUtil.memAddress(data)),
          (long) data.remaining());
    });
  }

  /** Uploads quads as plain vertices. */
  public void uploadVertices(long byteOffset, Quads quads) {
    NativeLibrary.run(() -> {
      GpuFunctions.MIRROR_UPLOAD.invokeExact(
          this.handle,
          byteOffset,
          quads.shape.kind,
          MemorySegment.ofAddress(MemoryUtil.memAddress(quads.data)),
          quads.shape.units,
          MemorySegment.ofArray(quads.origin),
          MemorySegment.ofArray(quads.materials),
          quads.materials.length);
    });
  }
}
