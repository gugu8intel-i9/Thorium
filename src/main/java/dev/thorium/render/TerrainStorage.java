package dev.thorium.render;

import dev.thorium.Thorium;
import dev.thorium.mesh.MaterialRegistry;
import dev.thorium.mesh.QuadFormat;
import dev.thorium.mesh.SpriteRegistry;
import dev.thorium.mesh.ThoriumMesh;
import dev.thorium.world.ThoriumSection;
import dev.thorium.world.TranslucentSorter;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.system.MemoryUtil;

/**
 * Keeps every built section in memory, and as many as fit on the graphics card. Sections out of
 * view make room when it is full, and come back from memory when they are seen again.
 */
public final class TerrainStorage {
  private static final long RESTORE_BYTES_PER_FRAME = 16L << 20;
  private static final long FIRST_INDICES = 1L << 20;

  /** The two triangles of a quad. */
  private static final int[] QUAD_INDICES = {0, 1, 2, 0, 2, 3};

  private static final int CORNERS = 4;
  private final long budget = VideoMemory.budget();
  private final MaterialTable materials = new MaterialTable();
  private final TerrainArenas arenas;
  private final GpuArena indices =
      new GpuArena("Thorium index arena", Integer.BYTES, FIRST_INDICES, 0);
  private final Residency residency = new Residency();
  private final IntArrayList freeSlots = new IntArrayList();
  private int nextSlot;
  private long ramBytes;
  private int evictedCount;
  private long evictedTotal;
  private long restoredTotal;
  private boolean fullWarned;

  TerrainStorage(boolean plainVertices) {
    this.arenas = new TerrainArenas(this.materials, this.budget, plainVertices);
  }

  MaterialTable materials() {
    return this.materials;
  }

  TerrainArenas arenas() {
    return this.arenas;
  }

  int indexBuffer() {
    return this.indices.buffer();
  }

  int slotCapacity() {
    return this.nextSlot;
  }

  public long usedBytes() {
    return this.arenas.usedBytes();
  }

  public long budgetBytes() {
    return this.budget;
  }

  public long ramBytes() {
    return this.ramBytes;
  }

  /** How many sections are only in memory now, and how often any went there and came back. */
  public int evictedCount() {
    return this.evictedCount;
  }

  public long evictedTotal() {
    return this.evictedTotal;
  }

  public long restoredTotal() {
    return this.restoredTotal;
  }

  public void useMaterials(MaterialRegistry registry, SpriteRegistry sprites) {
    this.materials.use(registry, sprites);
  }

  /** Puts a new mesh in place of the section's old one. */
  public void upload(ThoriumSection section, ThoriumMesh mesh, long fadeStart) {
    this.release(section);
    if (mesh.isEmpty()) {
      return;
    }
    section.fadeStart = fadeStart;
    section.translucentCentroids = mesh.translucentCentroids;
    for (int layer = 0; layer < mesh.free.length; layer++) {
      section.freeQuads[layer] = mesh.freeQuads(layer);
    }
    this.copyToMemory(section, mesh);
    this.evictedCount++;
    int quads = section.freeQuads[ThoriumMesh.TRANSLUCENT];
    if (quads == 0) {
      this.place(section, null);
      return;
    }
    int[] order =
        mesh.translucentOrder != null ? mesh.translucentOrder : IntStream.range(0, quads).toArray();
    if (this.place(section, order)) {
      section.sortX = mesh.sortX;
      section.sortY = mesh.sortY;
      section.sortZ = mesh.sortZ;
    }
  }

  private void copyToMemory(ThoriumSection section, ThoriumMesh mesh) {
    long total = 0L;
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      long used = Kind.data(mesh, kind).length * (long) Integer.BYTES / Kind.unitBytes(kind);
      section.kindDataUnits[kind] = used;
      section.kindUnits[kind] = this.arenas.roundUp(kind, used);
      section.ramOffset[kind] = total;
      total += section.kindUnits[kind] * Kind.unitBytes(kind);
    }
    ByteBuffer copy = MemoryUtil.memCalloc(Math.toIntExact(total));
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      int size = (int) (section.kindUnits[kind] * Kind.unitBytes(kind));
      IntBuffer ints =
          copy.slice((int) section.ramOffset[kind], size).order(copy.order()).asIntBuffer();
      ints.put(Kind.data(mesh, kind));
      if (Kind.isGrid(kind)) {
        for (int i = ints.position(); i < ints.capacity(); i += ThoriumMesh.GRID_INTS) {
          ints.put(i, QuadFormat.GRID_SKIP);
        }
      }
    }
    section.ramCopy = copy;
    section.ramBytes = total;
    this.ramBytes += total;
  }

  /** Notes what is in view, and brings back from memory what is missing, a little each frame. */
  public void beginFrame(Collection<ThoriumSection> visible, Vec3 camera) {
    this.materials.sync();
    this.residency.beginFrame(visible, camera);
    this.arenas.growAhead();
    if (this.evictedCount == 0) {
      return;
    }
    long left = RESTORE_BYTES_PER_FRAME;
    for (ThoriumSection section : visible) {
      if (section.ramCopy != null && section.slot < 0) {
        left -= section.ramBytes;
        if (!this.restore(section, camera) || left <= 0L) {
          return;
        }
      }
    }
  }

  private boolean restore(ThoriumSection section, Vec3 camera) {
    int quads = section.freeQuads[ThoriumMesh.TRANSLUCENT];
    int[] order =
        quads > 0
            ? TranslucentSorter.sort(section.translucentCentroids, quads, section, camera)
            : null;
    if (!this.place(section, order)) {
      return false;
    }
    this.restoredTotal++;
    if (order != null) {
      section.sortX = camera.x;
      section.sortY = camera.y;
      section.sortZ = camera.z;
    }
    return true;
  }

  /** Copies a section from memory to the graphics card, if there is or can be made room. */
  private boolean place(ThoriumSection section, int[] order) {
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      if (section.kindUnits[kind] != 0L) {
        section.kindOffset[kind] = this.makeRoom(kind, section.kindUnits[kind]);
        if (section.kindOffset[kind] < 0L) {
          this.undo(section, kind);
          return false;
        }
      }
    }
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      if (section.kindOffset[kind] >= 0L) {
        this.arenas.upload(section, kind);
      }
    }
    section.slot =
        this.freeSlots.isEmpty()
            ? this.nextSlot++
            : this.freeSlots.removeInt(this.freeSlots.size() - 1);
    if (order != null) {
      this.uploadIndices(section, order);
    }
    this.residency.add(section);
    this.evictedCount--;
    return true;
  }

  private long makeRoom(int kind, long units) {
    long offset = this.arenas.allocate(kind, units);
    while (offset < 0L && this.evictFor(kind, units * this.arenas.gpuUnitBytes(kind))) {
      offset = this.arenas.allocate(kind, units);
    }
    return offset;
  }

  private void undo(ThoriumSection section, int failedKind) {
    for (int kind = 0; kind < failedKind; kind++) {
      if (section.kindOffset[kind] >= 0L) {
        this.arenas.free(kind, section.kindOffset[kind], section.kindUnits[kind]);
        section.kindOffset[kind] = -1L;
      }
    }
    if (!this.fullWarned) {
      this.fullWarned = true;
      Thorium.LOGGER.warn(
          "Thorium VRAM budget ({} MB) is too small for what is on screen; lower the render distance or raise \"vramBudgetMB\"",
          this.budget >> 20);
    }
  }

  private boolean evictFor(int kind, long bytes) {
    long overfull = this.usedBytes() + bytes - this.budget * 9L / 10L;
    List<ThoriumSection> victims = this.residency.victims(kind, Math.max(bytes, overfull));
    for (ThoriumSection victim : victims) {
      this.removeFromGpu(victim);
      this.evictedCount++;
      this.evictedTotal++;
    }
    return !victims.isEmpty();
  }

  private void removeFromGpu(ThoriumSection section) {
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      if (section.kindOffset[kind] >= 0L) {
        this.arenas.writePages(section, kind, false);
        this.arenas.free(kind, section.kindOffset[kind], section.kindUnits[kind]);
        section.kindOffset[kind] = -1L;
      }
    }
    this.freeIndices(section);
    if (section.slot >= 0) {
      this.freeSlots.add(section.slot);
      section.slot = -1;
    }
    this.residency.remove(section);
  }

  private void freeIndices(ThoriumSection section) {
    if (section.indexOffset >= 0L) {
      this.indices.free(section.indexOffset, section.indexCount);
      section.indexOffset = -1L;
      section.indexCount = 0;
    }
  }

  /** Sets the order in which a section's see-through faces are drawn. */
  public void uploadIndices(ThoriumSection section, int[] order) {
    int[] data = new int[order.length * QUAD_INDICES.length];
    for (int i = 0; i < data.length; i++) {
      data[i] = order[i / QUAD_INDICES.length] * CORNERS + QUAD_INDICES[i % QUAD_INDICES.length];
    }
    long offset = data.length == 0 ? -1L : this.indices.allocate(data.length, Long.MAX_VALUE);
    this.freeIndices(section);
    if (offset >= 0L) {
      this.indices.upload(offset, data);
      section.indexOffset = offset;
      section.indexCount = data.length;
    }
  }

  /** Forgets a section's mesh, on the graphics card and in memory. */
  public void release(ThoriumSection section) {
    if (section.ramCopy != null) {
      if (section.slot < 0) {
        this.evictedCount--;
      }
      MemoryUtil.memFree(section.ramCopy);
      section.ramCopy = null;
      this.ramBytes -= section.ramBytes;
    }
    this.removeFromGpu(section);
    section.ramBytes = 0L;
    Arrays.fill(section.kindUnits, 0L);
    Arrays.fill(section.kindDataUnits, 0L);
    Arrays.fill(section.freeQuads, 0);
    section.translucentCentroids = null;
  }
}
