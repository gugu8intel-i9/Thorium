package dev.thorium.render;

import dev.thorium.Thorium;
import dev.thorium.gpu.Gpu;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

public final class GpuArena {
   private final String name;
   private final int unitBytes;
   private final int textureFormat;
   private static final int R32I = 33333;
   private static final int MAX_TEXTURE_BUFFER_SIZE = 35883;
   private final RangeAllocator allocator;
   private final Gpu gpu = Gpu.require();
   private final int handle;
   private long maxTexelBytes;
   private int clearWord = -1;
   private boolean limitWarned;
   /** Size of the bigger buffer this arena is moving to a piece at a time, or 0. */
   private long growingTo;

   public GpuArena(String name, int unitBytes, long initialUnits, int textureFormat) {
      this(name, unitBytes, initialUnits, textureFormat, false);
   }

   public GpuArena(String name, int unitBytes, long initialUnits, int textureFormat, boolean cpuOnly) {
      this.name = name;
      this.unitBytes = unitBytes;
      this.textureFormat = textureFormat;
      this.allocator = new RangeAllocator(initialUnits);
      this.handle = cpuOnly ? -1 : this.gpu.arenaCreate(initialUnits * unitBytes, textureFormat);
   }

   public boolean cpuOnly() {
      return this.handle < 0;
   }

   public void keepCleared(int word) {
      this.clearWord = word;
      this.fill(0L, this.allocator.capacity());
   }

   private void fill(long offsetUnits, long units) {
      if (this.clearWord >= 0 && units > 0L && this.handle >= 0) {
         this.gpu.arenaFill(this.handle, offsetUnits, units, this.unitBytes, this.clearWord);
      }
   }

   public int buffer() {
      return this.handle < 0 ? 0 : this.gpu.arenaBuffer(this.handle);
   }

   public int texture() {
      return this.handle < 0 ? 0 : this.gpu.arenaTexture(this.handle);
   }

   public long usedBytes() {
      return this.allocator.used() * this.unitBytes;
   }

   public long capacityBytes() {
      return this.allocator.capacity() * this.unitBytes;
   }

   public long allocate(long units) {
      return this.allocate(units, Long.MAX_VALUE);
   }

   public long allocate(long units, long capUnits) {
      long offset;
      for (offset = this.allocator.allocate(units); offset < 0L; offset = this.allocator.allocate(units)) {
         long driverLimit = this.maxUnits();
         long limit = Math.min(driverLimit, Math.max(capUnits, this.allocator.capacity()));
         long current = this.allocator.capacity();
         if (current >= limit) {
            if (current >= driverLimit && !this.limitWarned) {
               this.limitWarned = true;
               Thorium.LOGGER
                  .warn("{} is full at the driver's texture buffer limit ({} MB); lower the render distance", this.name, current * this.unitBytes / 1048576L);
            }

            return -1L;
         }

         this.grow(Math.min(limit, Math.max(current + current / 4L, current + units)));
      }

      return offset;
   }

   private long maxUnits() {
      if (this.textureFormat != 0 && this.handle >= 0) {
         if (this.maxTexelBytes == 0L) {
            long texels = this.gpu.getIntegers(35883, 1)[0] & 4294967295L;
            int texelBytes = this.textureFormat == 33333 ? 4 : 16;
            this.maxTexelBytes = Math.max(texels, 65536L) * texelBytes;
         }

         return this.maxTexelBytes / this.unitBytes;
      } else {
         return Long.MAX_VALUE;
      }
   }

   public void ensureCapacityExact(long units) {
      if (units > this.allocator.capacity()) {
         this.grow(units);
      }
   }

   public void ensureCapacity(long units) {
      if (units > this.allocator.capacity()) {
         this.grow(Math.max(units, this.allocator.capacity() * 2L));
      }
   }

   public void clear(long offset, long units) {
      this.fill(offset, units);
   }

   public long usedUnits() {
      return this.allocator.used();
   }

   public long capacityUnits() {
      return this.allocator.capacity();
   }

   /** The size it has, or the one it is growing to. */
   public long plannedUnits() {
      return Math.max(this.allocator.capacity(), this.growingTo);
   }

   public void free(long offset, long units) {
      this.allocator.free(offset, units);
      this.fill(offset, units);
   }

   /** Moves on to a bigger buffer without one long pause: grows ahead of need, copying at most {@code stepBytes} a frame. */
   public void growAhead(long neededUnits, long limitUnits, long stepBytes) {
      long current = this.allocator.capacity();
      if (this.growingTo > 0L) {
         if (this.gpu.arenaGrowStep(this.handle, stepBytes)) {
            this.allocator.grow(this.growingTo);
            this.growingTo = 0L;
         }
      } else if (neededUnits > current * 17L / 20L) {
         long target = Math.min(current + current / 4L, limitUnits);
         if (target > current + current / 20L) {
            this.gpu.arenaGrowBegin(this.handle, target * this.unitBytes);
            this.growingTo = target;
         }
      }
   }

   private void grow(long newUnits) {
      newUnits = Math.max(newUnits, this.growingTo);
      this.growingTo = 0L;
      long oldBytes = this.allocator.capacity() * this.unitBytes;
      if (this.handle >= 0) {
         this.gpu.arenaGrow(this.handle, oldBytes, newUnits * this.unitBytes);
      }

      long oldUnits = this.allocator.capacity();
      this.allocator.grow(newUnits);
      this.fill(oldUnits, newUnits - oldUnits);
      Thorium.LOGGER.info("{} grew to {} MB", this.name, newUnits * this.unitBytes / 1048576L);
   }

   public void upload(long offsetUnits, int[] data, int length) {
      if (length != 0 && this.handle >= 0) {
         this.gpu.arenaUpload(this.handle, offsetUnits * this.unitBytes, data, length);
      }
   }

   public void upload(long byteOffset, ByteBuffer data) {
      if (this.handle >= 0) {
         this.gpu.arenaUpload(this.handle, byteOffset, MemoryUtil.memAddress(data), data.remaining());
      }
   }

   public void uploadVertices(long byteOffset, int kind, ByteBuffer quads, long units, int[] origin, float[] materials) {
      this.gpu.mirrorUpload(this.handle, byteOffset, kind, MemoryUtil.memAddress(quads), units, origin, materials);
   }

   public void close() {
      if (this.handle >= 0) {
         this.gpu.arenaDestroy(this.handle);
      }
   }
}
