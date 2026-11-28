package dev.thorium.render;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.gpu.Gpu;
import dev.thorium.mesh.MaterialRegistry;
import dev.thorium.mesh.SpriteRegistry;
import dev.thorium.mesh.ThoriumMesh;
import dev.thorium.world.SectionManager;
import dev.thorium.world.ThoriumSection;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryUtil;

public final class TerrainStorage {
   public static final int GRID_SOLID = 0;
   public static final int GRID_CUTOUT = 1;
   public static final int FREE_SOLID = 2;
   public static final int FREE_CUTOUT = 3;
   public static final int TRANSLUCENT = 4;
   public static final int KINDS = 5;
   public static final int PAGE_BYTES = 4096;
   private static final int RGBA32F = 34836;
   private static final int RGBA32UI = 36208;
   private static final int RGBA32I = 36226;
   public final GpuArena[] quads = new GpuArena[5];
   public final GpuArena[] pages = new GpuArena[5];
   public final GpuArena indices = new GpuArena("Thorium index arena", 4, 1048576L, 0);
   public final GpuArena materials = new GpuArena("Thorium material table", 32, 4096L, 34836);
   public final GpuArena sectionData = new GpuArena("Thorium section draw data", 64, 16384L, 0);
   private final IntArrayList freeSlots = new IntArrayList();
   private int nextSlot;
   private int materialsUploaded;
   @Nullable
   public GpuArena[] vertices;
   private float[] cpuMaterials = new float[0];
   private MaterialRegistry lastRegistry;
   private SpriteRegistry lastSprites;
   private final long budgetBytes = detectBudget();
   private final ReferenceOpenHashSet<ThoriumSection> resident = new ReferenceOpenHashSet();
   private int frame;
   private double camX;
   private double camY;
   private double camZ;
   private long ramBytes;
   private int evictedCount;
   private boolean fullWarned;
   public long evictedTotal;
   public long restoredTotal;
   private static final String[] KIND_NAMES = new String[]{"grid solid", "grid cutout", "free solid", "free cutout", "translucent"};

   public TerrainStorage() {
      for (int k = 0; k < 5; k++) {
         long initial = k == 0 ? 524288L : 131072L;
         this.quads[k] = new GpuArena("Thorium " + KIND_NAMES[k] + " quads", unitBytes(k), initial, 36208);
         this.pages[k] = new GpuArena("Thorium " + KIND_NAMES[k] + " pages", 16, initial / pageUnits(k), 36226);
         this.quads[k].keepCleared(k <= 1 ? 134217728 : 0);
      }
   }

   public static int unitBytes(int kind) {
      return kind <= 1 ? 16 : 32;
   }

   public static int pageUnits(int kind) {
      return 4096 / unitBytes(kind);
   }

   public void enableVertexMirror() {
      if (this.vertices == null) {
         this.vertices = new GpuArena[5];

         for (int k = 0; k < 5; k++) {
            long units = this.quads[k].capacityUnits();
            this.quads[k].close();
            this.pages[k].close();
            this.quads[k] = new GpuArena("Thorium " + KIND_NAMES[k] + " quads", unitBytes(k), units, 0, true);
            this.pages[k] = new GpuArena("Thorium " + KIND_NAMES[k] + " pages", 16, units / pageUnits(k), 0, true);
            this.vertices[k] = new GpuArena("Thorium " + KIND_NAMES[k] + " vertices", VertexMirror.mirrorUnitBytes(k), this.quads[k].capacityUnits(), 0);
            this.vertices[k].keepCleared(0);
         }
      }
   }

   public long usedBytes() {
      long total = 0L;

      for (int k = 0; k < 5; k++) {
         total += this.quads[k].usedBytes() * this.bytesPerQuadByte(k) / unitBytes(k);
      }

      return total;
   }

   /**
    * Tier C: free cutout quads (leaves and other cut-out shapes) live in the grid cutout arena, so both are drawn in one
    * group with back-face culling on. (The native draw turns culling off for the free cutout group, made for
    * two-sided fluids, which are never in it; drawing every leaf's back face only to discard it cost fill rate.)
    */
   public boolean cutoutTogether() {
      return this.vertices != null;
   }

   /** The arena a kind's data lives in. */
   private int home(int kind) {
      return this.cutoutTogether() && kind == 3 ? 1 : kind;
   }

   /** A kind's units counted in its home arena's units (two free halves make one grid quad). */
   private long homeUnits(int kind, long units) {
      return this.cutoutTogether() && kind == 3 ? units / 2L : units;
   }

   private long bytesPerQuadByte(int kind) {
      return this.vertices != null ? VertexMirror.mirrorUnitBytes(kind) : unitBytes(kind);
   }

   private static int[] kindData(ThoriumMesh mesh, int kind) {
      return switch (kind) {
         case 0 -> mesh.grid[0];
         case 1 -> mesh.grid[1];
         case 2 -> mesh.free[0];
         case 3 -> mesh.free[1];
         default -> mesh.free[2];
      };
   }

   public boolean upload(ThoriumSection section, ThoriumMesh mesh, long fadeStart) {
      this.release(section);
      if (mesh.isEmpty()) {
         return true;
      } else {
         long totalBytes = 0L;

         for (int kind = 0; kind < 5; kind++) {
            int[] data = kindData(mesh, kind);
            int intsPerUnit = unitBytes(kind) / 4;
            int pageUnits = pageUnits(kind);
            long dataUnits = data.length / intsPerUnit;
            long units = (dataUnits + pageUnits - 1L) / pageUnits * pageUnits;
            section.kindDataUnits[kind] = dataUnits;
            section.kindUnits[kind] = units;
            section.ramOffset[kind] = totalBytes;
            totalBytes += units * unitBytes(kind);
         }

         ByteBuffer ram = MemoryUtil.memCalloc((int)totalBytes);

         for (int kind = 0; kind < 5; kind++) {
            int[] data = kindData(mesh, kind);
            if (data.length != 0) {
               int base = (int)section.ramOffset[kind];
               ram.position(base);
               ram.asIntBuffer().put(data);
               if (kind <= 1) {
                  int bytes = (int)(section.kindUnits[kind] * unitBytes(kind));

                  for (int o = data.length * 4; o < bytes; o += 16) {
                     ram.putInt(base + o, 134217728);
                  }
               }
            }
         }

         ram.clear();
         section.ramCopy = ram;
         section.vramBytes = totalBytes;
         this.ramBytes += totalBytes;
         section.fadeStart = fadeStart;

         for (int l = 0; l < 3; l++) {
            section.freeQuads[l] = mesh.freeQuads(l);
         }

         for (int l = 0; l < 2; l++) {
            System.arraycopy(mesh.gridDirCounts[l], 0, section.gridDirCounts[l], 0, 6);
         }

         section.translucentCentroids = mesh.translucentCentroids;
         this.evictedCount++;
         int[] order = section.freeQuads[2] > 0 ? (mesh.translucentOrder != null ? mesh.translucentOrder : identity(section.freeQuads[2])) : null;
         if (!this.place(section, order)) {
            return false;
         } else {
            if (order != null) {
               section.sortX = mesh.sortX;
               section.sortY = mesh.sortY;
               section.sortZ = mesh.sortZ;
            }

            return true;
         }
      }
   }

   public boolean restore(ThoriumSection section, double camX, double camY, double camZ) {
      if (section.ramCopy != null && section.slot < 0) {
         int[] order = null;
         if (section.freeQuads[2] > 0) {
            order = SectionManager.sortTranslucent(
               section.translucentCentroids,
               section.freeQuads[2],
               (float)(camX - section.minBlockX()),
               (float)(camY - section.minBlockY()),
               (float)(camZ - section.minBlockZ())
            );
         }

         if (!this.place(section, order)) {
            return false;
         } else {
            this.restoredTotal++;
            if (order != null) {
               section.sortX = camX;
               section.sortY = camY;
               section.sortZ = camZ;
            }

            return true;
         }
      } else {
         return true;
      }
   }

   private long capUnits(int kind) {
      long others = 0L;

      for (int k = 0; k < 5; k++) {
         if (k != kind) {
            others += this.quads[k].capacityUnits() * this.bytesPerQuadByte(k);
         }
      }

      return Math.max(0L, this.budgetBytes - others) / this.bytesPerQuadByte(kind);
   }

   private boolean place(ThoriumSection section, int[] order) {
      long[] offsets = new long[5];
      Arrays.fill(offsets, -1L);

      for (int kind = 0; kind < 5; kind++) {
         long units = section.kindUnits[kind];
         if (units != 0L) {
            int home = this.home(kind);
            long homeUnits = this.homeUnits(kind, units);
            long offset = this.quads[home].allocate(homeUnits, this.capUnits(home));

            while (offset < 0L && this.evictFor(kind, homeUnits * this.bytesPerQuadByte(home))) {
               offset = this.quads[home].allocate(homeUnits, this.capUnits(home));
            }

            if (offset < 0L) {
               for (int k = 0; k < kind; k++) {
                  if (offsets[k] >= 0L) {
                     this.quads[this.home(k)].free(offsets[k], this.homeUnits(k, section.kindUnits[k]));
                  }
               }

               if (!this.fullWarned) {
                  this.fullWarned = true;
                  Thorium.LOGGER
                     .warn(
                        "Thorium VRAM budget ({} MB) is too small for what is on screen; lower the render distance or raise \"vramBudgetMB\"",
                        this.budgetBytes >> 20
                     );
               }

               return false;
            }

            offsets[kind] = offset;
         }
      }

      section.slot = this.freeSlots.isEmpty() ? this.nextSlot++ : this.freeSlots.removeInt(this.freeSlots.size() - 1);

      for (int kindx = 0; kindx < 5; kindx++) {
         section.kindOffset[kindx] = offsets[kindx];
         if (offsets[kindx] >= 0L) {
            ByteBuffer slice = section.ramCopy.slice((int)section.ramOffset[kindx], (int)(section.kindUnits[kindx] * unitBytes(kindx)));
            if (this.vertices == null) {
               this.quads[kindx].upload(offsets[kindx] * unitBytes(kindx), slice);
            } else {
               this.uploadVertices(kindx, offsets[kindx], section.kindUnits[kindx], slice.order(ByteOrder.nativeOrder()), section);
            }

            if (this.vertices == null) {
               this.writePages(kindx, offsets[kindx], section.kindUnits[kindx], section, false);
            }
         }
      }

      section.gridOffset[0] = section.kindOffset[0];
      section.gridOffset[1] = section.kindOffset[1];
      section.freeOffset[0] = section.kindOffset[2];
      section.freeOffset[1] = section.kindOffset[3];
      section.freeOffset[2] = section.kindOffset[4];
      if (order != null) {
         this.uploadIndices(section, order);
      }

      this.writeSectionData(section);
      this.resident.add(section);
      this.evictedCount--;
      return true;
   }

   private boolean evictFor(int kind, long bytes) {
      ThoriumSection[] candidates = new ThoriumSection[this.resident.size()];
      double[] distances = new double[candidates.length];
      long[] sizes = new long[candidates.length];
      int n = 0;
      ObjectIterator target = this.resident.iterator();

      while (target.hasNext()) {
         ThoriumSection s = (ThoriumSection)target.next();
         if (s.residencyFrame != this.frame && s.kindUnits[kind] != 0L) {
            double dx = s.minBlockX() + 8 - this.camX;
            double dy = s.minBlockY() + 8 - this.camY;
            double dz = s.minBlockZ() + 8 - this.camZ;
            candidates[n] = s;
            distances[n] = dx * dx + dy * dy + dz * dz;
            sizes[n] = s.vramBytes;
            n++;
         }
      }

      long targetx = Math.max(bytes, this.usedBytes() + bytes - this.budgetBytes * 9L / 10L);
      int[] victims = Residency.pickVictims(distances, sizes, n, targetx);

      for (int i : victims) {
         this.evict(candidates[i]);
      }

      return victims.length > 0;
   }

   public void evict(ThoriumSection section) {
      if (section.slot >= 0) {
         this.freeGpu(section);
         this.evictedCount++;
         this.evictedTotal++;
      }
   }

   private void freeGpu(ThoriumSection section) {
      for (int kind = 0; kind < 5; kind++) {
         if (section.kindOffset[kind] >= 0L) {
            int home = this.home(kind);
            long homeUnits = this.homeUnits(kind, section.kindUnits[kind]);
            if (this.vertices == null) {
               this.writePages(kind, section.kindOffset[kind], section.kindUnits[kind], section, true);
            }

            this.quads[home].free(section.kindOffset[kind], homeUnits);
            if (this.vertices != null) {
               this.vertices[home].clear(section.kindOffset[kind], homeUnits);
            }

            section.kindOffset[kind] = -1L;
         }
      }

      if (section.indexOffset >= 0L) {
         this.indices.free(section.indexOffset, section.indexCount);
         section.indexOffset = -1L;
         section.indexCount = 0;
      }

      if (section.slot >= 0) {
         ByteBuffer zero = MemoryUtil.memCalloc(64);
         this.sectionData.upload(section.slot * 64L, zero);
         MemoryUtil.memFree(zero);
         this.freeSlots.add(section.slot);
         section.slot = -1;
      }

      this.resident.remove(section);
   }

   public void beginFrame(List<ThoriumSection> visible, double camX, double camY, double camZ) {
      this.frame++;
      this.camX = camX;
      this.camY = camY;
      this.camZ = camZ;

      for (ThoriumSection s : visible) {
         s.residencyFrame = this.frame;
      }
   }

   private static int[] identity(int n) {
      int[] order = new int[n];
      int i = 0;

      while (i < n) {
         order[i] = i++;
      }

      return order;
   }

   private void uploadVertices(int kind, long offset, long units, ByteBuffer slice, ThoriumSection section) {
      int home = this.home(kind);
      GpuArena mirror = this.vertices[home];
      mirror.ensureCapacityExact(this.quads[home].capacityUnits());
      if (kind <= 1 && this.lastRegistry != null && this.lastRegistry.count() > this.materialsUploaded) {
         this.syncMaterials(this.lastRegistry, this.lastSprites);
      }

      int[] origin = new int[]{section.minBlockX(), section.minBlockY(), section.minBlockZ(), (int)section.fadeStart};
      // Converted as its own kind, placed by its home arena's layout.
      mirror.uploadVertices(offset * VertexMirror.mirrorUnitBytes(home), kind, slice, units, origin, this.cpuMaterials);
   }

   private void writePages(int kind, long offset, long units, ThoriumSection section, boolean clear) {
      int first = (int)(offset / pageUnits(kind));
      int count = (int)(units / pageUnits(kind));
      this.pages[kind].ensureCapacity(this.quads[kind].capacityBytes() / 4096L);
      int[] entries = new int[count * 4];

      for (int i = 0; i < count; i++) {
         entries[i * 4] = clear ? 0 : section.minBlockX();
         entries[i * 4 + 1] = clear ? 0 : section.minBlockY();
         entries[i * 4 + 2] = clear ? 0 : section.minBlockZ();
         entries[i * 4 + 3] = clear ? 0 : (int)section.fadeStart;
      }

      this.pages[kind].upload(first, entries, entries.length);
   }

   private void writeSectionData(ThoriumSection section) {
      this.sectionData.ensureCapacity(section.slot + 1L);
      ByteBuffer data = MemoryUtil.memCalloc(64);
      data.putInt(0, section.minBlockX()).putInt(4, section.minBlockY()).putInt(8, section.minBlockZ());
      data.putInt(16, (int)Math.max(section.gridOffset[0], 0L)).putInt(20, (int)Math.max(section.gridOffset[1], 0L));
      data.putInt(24, (int)Math.max(section.freeOffset[0], 0L)).putInt(28, (int)Math.max(section.freeOffset[1], 0L));

      for (int layer = 0; layer < 2; layer++) {
         int[] counts = section.gridDirCounts[layer];

         for (int pair = 0; pair < 3; pair++) {
            int packed = Math.min(counts[pair * 2], 65535) | Math.min(counts[pair * 2 + 1], 65535) << 16;
            data.putInt(32 + (layer * 3 + pair) * 4, packed);
         }
      }

      data.putInt(56, section.freeQuads[0]).putInt(60, section.freeQuads[1]);
      this.sectionData.upload(section.slot * 64L, data);
      MemoryUtil.memFree(data);
   }

   public void uploadIndices(ThoriumSection section, int[] order) {
      int[] data = new int[order.length * 6];

      for (int i = 0; i < order.length; i++) {
         int v = order[i] * 4;
         int o = i * 6;
         data[o] = v;
         data[o + 1] = v + 1;
         data[o + 2] = v + 2;
         data[o + 3] = v;
         data[o + 4] = v + 2;
         data[o + 5] = v + 3;
      }

      long offset = data.length == 0 ? -1L : this.indices.allocate(data.length);
      if (section.indexOffset >= 0L) {
         this.indices.free(section.indexOffset, section.indexCount);
      }

      section.indexOffset = -1L;
      section.indexCount = 0;
      if (offset >= 0L) {
         this.indices.upload(offset, data, data.length);
         section.indexOffset = offset;
         section.indexCount = data.length;
      }
   }

   public void release(ThoriumSection section) {
      boolean wasEvicted = section.ramCopy != null && section.slot < 0;
      this.freeGpu(section);
      if (section.ramCopy != null) {
         MemoryUtil.memFree(section.ramCopy);
         section.ramCopy = null;
         this.ramBytes = this.ramBytes - section.vramBytes;
         if (wasEvicted) {
            this.evictedCount--;
         }
      }

      section.vramBytes = 0L;
      Arrays.fill(section.kindUnits, 0L);
      Arrays.fill(section.kindDataUnits, 0L);
      Arrays.fill(section.freeQuads, 0);

      for (int[] counts : section.gridDirCounts) {
         Arrays.fill(counts, 0);
      }

      section.translucentCentroids = null;
   }

   public long budgetBytes() {
      return this.budgetBytes;
   }

   public long ramBytes() {
      return this.ramBytes;
   }

   public int evictedCount() {
      return this.evictedCount;
   }

   private static long detectBudget() {
      int configured = ThoriumConfig.get().vramBudgetMB;
      GLCapabilities caps = GL.getCapabilities();
      long budget;
      String source;
      if (configured > 0) {
         budget = (long)configured << 20;
         source = "config";
      } else if (caps.GL_NVX_gpu_memory_info) {
         budget = (Gpu.require().getIntegers(36935, 1)[0] & 4294967295L) * 1024L * 2L / 5L;
         source = "40% of dedicated VRAM";
      } else if (caps.GL_ATI_meminfo) {
         int[] info = Gpu.require().getIntegers(34812, 4);
         budget = (info[0] & 4294967295L) * 1024L * 2L / 5L;
         source = "40% of free VRAM";
      } else {
         budget = 268435456L;
         source = "default (driver doesn't report VRAM)";
      }

      budget = Math.max(budget, 33554432L);
      Thorium.LOGGER.info("Thorium terrain VRAM budget: {} MB ({})", budget >> 20, source);
      return budget;
   }

   public void resetMaterials() {
      this.materialsUploaded = 0;
   }

   public void syncMaterials(MaterialRegistry registry, SpriteRegistry sprites) {
      this.lastRegistry = registry;
      this.lastSprites = sprites;
      int count = registry.count();
      int from = this.materialsUploaded;
      if (count != from) {
         int[] entries = registry.entries(from, count);
         float[] rects = sprites.snapshotRects();
         this.materials.ensureCapacity(count);
         if (this.cpuMaterials.length < count * 8) {
            this.cpuMaterials = Arrays.copyOf(this.cpuMaterials, Math.max(count * 8, this.cpuMaterials.length * 2));
         }

         ByteBuffer data = MemoryUtil.memAlloc((count - from) * 32);

         for (int i = 0; i < count - from; i++) {
            int sprite = entries[i * 2];
            int rgb = entries[i * 2 + 1];
            int o = i * 32;
            data.putFloat(o, rects[sprite * 4]).putFloat(o + 4, rects[sprite * 4 + 1]);
            data.putFloat(o + 8, rects[sprite * 4 + 2]).putFloat(o + 12, rects[sprite * 4 + 3]);
            data.putFloat(o + 16, (rgb >> 16 & 0xFF) / 255.0F).putFloat(o + 20, (rgb >> 8 & 0xFF) / 255.0F);
            data.putFloat(o + 24, (rgb & 0xFF) / 255.0F).putFloat(o + 28, 1.0F);
            int c = (from + i) * 8;
            this.cpuMaterials[c] = rects[sprite * 4];
            this.cpuMaterials[c + 1] = rects[sprite * 4 + 1];
            this.cpuMaterials[c + 2] = rects[sprite * 4 + 2];
            this.cpuMaterials[c + 3] = rects[sprite * 4 + 3];
            this.cpuMaterials[c + 4] = (rgb >> 16 & 0xFF) / 255.0F;
            this.cpuMaterials[c + 5] = (rgb >> 8 & 0xFF) / 255.0F;
            this.cpuMaterials[c + 6] = (rgb & 0xFF) / 255.0F;
            this.cpuMaterials[c + 7] = 1.0F;
         }

         this.materials.upload(from * 32L, data);
         MemoryUtil.memFree(data);
         this.materialsUploaded = count;
      }
   }

   public int slotCapacity() {
      return this.nextSlot;
   }

   public void close() {
      for (int k = 0; k < 5; k++) {
         this.quads[k].close();
         this.pages[k].close();
      }

      this.indices.close();
      this.materials.close();
      this.sectionData.close();
      if (this.vertices != null) {
         for (GpuArena arena : this.vertices) {
            arena.close();
         }
      }
   }
}
