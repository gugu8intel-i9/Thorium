package dev.thorium.render;

import dev.thorium.Thorium;
import dev.thorium.mesh.MaterialRegistry;
import dev.thorium.mesh.QuadFormat;
import dev.thorium.mesh.SpriteRegistry;
import dev.thorium.mesh.ThoriumMesh;
import dev.thorium.world.ThoriumSection;
import dev.thorium.world.TranslucentSorter;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

/**
 * Keeps every built section in memory, and as many as fit on the graphics card. Sections out of
 * view make room when it is full, and come back from memory when they are seen again.
 */
public final class TerrainStorage {
  private static final long RESTORE_BYTES_PER_FRAME = 16L << 20;
  private final long budget = VideoMemory.budget();
  private final MaterialTable materials = new MaterialTable();
  private final TerrainArenas arenas;
  private final IndexLists indices = new IndexLists();
  private final Residency residency = new Residency();
  private final IntList freeSlots = new IntArrayList();
  private int nextSlot;
  private long ramBytes;
  private long uploads;
  private long lastUpload;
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

  /** How much of the graphics card's memory is in use. */
  public long usedBytes() {
    return this.arenas.usedBytes();
  }

  /** How much of it may be used. */
  public long budgetBytes() {
    return this.budget;
  }

  long ramBytes() {
    return this.ramBytes;
  }

  /** How many sections are only in memory now, and how often any went there and came back. */
  public int evictedCount() {
    return this.evictedCount;
  }

  /** How many meshes had to go to make room. */
  public long evictedTotal() {
    return this.evictedTotal;
  }

  /** How many of them came back from memory. */
  public long restoredTotal() {
    return this.restoredTotal;
  }

  /** Counts the meshes sent to the graphics card. */
  long uploads() {
    return this.uploads;
  }

  /** When the last mesh began to fade in, in Minecraft's milliseconds. */
  long lastUpload() {
    return this.lastUpload;
  }

  /** Which textures whole block faces can repeat. */
  public SpriteRegistry.Tiles tileLimits() {
    return TileStack.limits();
  }

  /** Takes the textures and colours of a new world. */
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
    this.lastUpload = Math.max(this.lastUpload, fadeStart);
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
  private boolean place(ThoriumSection section, int @Nullable [] order) {
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      if (section.kindUnits[kind] != 0L) {
        section.kindOffset[kind] = this.makeRoom(kind, section.kindUnits[kind]);
        if (section.kindOffset[kind] < 0L) {
          this.undo(section, kind);
          return false;
        }
      }
    }
    this.uploads++;
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      if (section.kindOffset[kind] >= 0L) {
        this.arenas.upload(section, kind);
      }
    }
    if (this.freeSlots.isEmpty()) {
      section.slot = this.nextSlot;
      this.nextSlot++;
    } else {
      section.slot = this.freeSlots.removeLast();
    }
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
      long megabytes = this.budget >> 20;
      Thorium.LOGGER.warn(
          "Thorium VRAM budget ({} MB) is too small for what is on screen;"
              + " lower the render distance or raise \"vramBudgetMB\"",
          megabytes);
    }
  }

  private boolean evictFor(int kind, long bytes) {
    long overfull = this.usedBytes() + bytes - this.budget * 9L / 10L;
    List<ThoriumSection> victims = this.residency.victims(kind, Math.max(bytes, overfull));
    for (ThoriumSection victim : victims) {
      this.dropFromGpu(victim);
      this.evictedCount++;
      this.evictedTotal++;
    }
    return !victims.isEmpty();
  }

  private void dropFromGpu(ThoriumSection section) {
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      if (section.kindOffset[kind] >= 0L) {
        this.arenas.writePages(section, kind, false);
        this.arenas.free(kind, section.kindOffset[kind], section.kindUnits[kind]);
        section.kindOffset[kind] = -1L;
      }
    }
    this.indices.free(section);
    if (section.slot >= 0) {
      this.freeSlots.add(section.slot);
      section.slot = -1;
    }
    this.residency.remove(section);
  }

  /** Sets the order in which a section's see-through faces are drawn. */
  public void uploadIndices(ThoriumSection section, int[] order) {
    this.indices.upload(section, order);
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
    this.dropFromGpu(section);
    section.ramBytes = 0L;
    Arrays.fill(section.kindUnits, 0L);
    Arrays.fill(section.kindDataUnits, 0L);
    Arrays.fill(section.freeQuads, 0);
    section.translucentCentroids = null;
  }
}
