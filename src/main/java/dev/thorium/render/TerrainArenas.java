package dev.thorium.render;

import dev.thorium.gpu.GpuBuffer;
import dev.thorium.mesh.QuadFormat;
import dev.thorium.world.ThoriumSection;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL30;

/**
 * The graphics card's buffers for quads, one for each kind. The shaders either read the quads
 * themselves and look up whose they are by 4 KB page, or (tier C) get plain vertices made from
 * them.
 */
final class TerrainArenas {
  private static final int PAGE_BYTES = 4096;
  private static final int PAGE_ENTRY_INTS = 4;
  private static final int VERTEX_PAGE_UNITS = 8;
  private static final long FIRST_SOLID_UNITS = 1L << 19;
  private static final long FIRST_UNITS = 1L << 17;
  private static final long MOST_FIRST_UNITS = 1_500_000L;
  private static final long SOLID_PER_COLUMN = 3400L;
  private static final long PLANTS_PER_COLUMN = 1000L;
  private static final long GROW_BYTES_PER_FRAME = 8L << 20;
  private final GpuArena[] quads = new GpuArena[Kind.COUNT];
  private final GpuArena[] pages = new GpuArena[Kind.COUNT];
  private final GpuArena[] vertices = new GpuArena[Kind.COUNT];
  private final MaterialTable materials;
  private final long budget;
  private final boolean plainVertices;

  TerrainArenas(MaterialTable materials, long budget, boolean plainVertices) {
    this.materials = materials;
    this.budget = budget;
    this.plainVertices = plainVertices;
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      String name = "Thorium " + Kind.label(kind);
      long units = this.firstUnits(kind);
      long pageCount = units / pageUnits(kind);
      if (plainVertices) {
        this.quads[kind] = GpuArena.bookkeeping(name + " quads", Kind.unitBytes(kind), units);
        this.vertices[kind] =
            new GpuArena(name + " vertices", Kind.vertexUnitBytes(kind), units, 0);
      } else {
        this.quads[kind] =
            new GpuArena(name + " quads", Kind.unitBytes(kind), units, GL30.GL_RGBA32UI);
        this.quads[kind].keepCleared(Kind.isGrid(kind) ? QuadFormat.GRID_SKIP : 0);
        this.pages[kind] =
            new GpuArena(
                name + " pages", PAGE_ENTRY_INTS * Integer.BYTES, pageCount, GL30.GL_RGBA32I);
      }
    }
  }

  private static int pageUnits(int kind) {
    return PAGE_BYTES / Kind.unitBytes(kind);
  }

  /**
   * Plain vertices get room for a hilly world at the current view distance: a bigger buffer later
   * would hold up a frame.
   */
  private long firstUnits(int kind) {
    long units = kind == Kind.GRID_SOLID ? FIRST_SOLID_UNITS : FIRST_UNITS;
    long perColumn =
        kind == Kind.GRID_SOLID
            ? SOLID_PER_COLUMN
            : kind == Kind.FREE_CUTOUT ? PLANTS_PER_COLUMN : 0L;
    if (!this.plainVertices || perColumn == 0L) {
      return units;
    }
    long across = 2L * Minecraft.getInstance().options.getEffectiveRenderDistance() + 1L;
    long share =
        this.budget * (kind == Kind.GRID_SOLID ? 6L : 1L) / 10L / Kind.vertexUnitBytes(kind);
    return Math.max(
        units, Math.min(Math.min(across * across * perColumn, MOST_FIRST_UNITS), share));
  }

  /**
   * Whole pages only matter where the shader looks the section up by page; plain vertices carry it
   * themselves.
   */
  long roundUp(int kind, long units) {
    long page = this.plainVertices ? VERTEX_PAGE_UNITS : pageUnits(kind);
    return (units + page - 1L) / page * page;
  }

  boolean plainVertices() {
    return this.plainVertices;
  }

  int vertexBuffer(int kind) {
    return this.plainVertices ? this.vertices[kind].buffer() : 0;
  }

  int quadTexture(int kind) {
    return this.quads[kind].texture();
  }

  int pageTexture(int kind) {
    return this.plainVertices ? 0 : this.pages[kind].texture();
  }

  /** What a unit really takes on the graphics card. */
  long gpuUnitBytes(int kind) {
    return this.plainVertices ? Kind.vertexUnitBytes(kind) : Kind.unitBytes(kind);
  }

  long usedBytes() {
    long total = 0L;
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      total += this.quads[kind].usedUnits() * this.gpuUnitBytes(kind);
    }
    return total;
  }

  /** How far one kind may grow with the others as big as they are. */
  private long mostUnits(int kind) {
    long others = 0L;
    for (int k = 0; k < Kind.COUNT; k++) {
      if (k != kind) {
        long units = this.quads[k].capacityUnits();
        others +=
            (this.plainVertices ? Math.max(units, this.vertices[k].plannedUnits()) : units)
                * this.gpuUnitBytes(k);
      }
    }
    return Math.max(0L, this.budget - others) / this.gpuUnitBytes(kind);
  }

  /** Returns where there is room, or -1. */
  long allocate(int kind, long units) {
    return this.quads[kind].allocate(units, this.mostUnits(kind));
  }

  void free(int kind, long offset, long units) {
    this.quads[kind].free(offset, units);
  }

  void growAhead() {
    if (!this.plainVertices) {
      return;
    }
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      this.vertices[kind].growAhead(
          this.quads[kind].usedUnits(), this.mostUnits(kind), GROW_BYTES_PER_FRAME);
      this.quads[kind].ensureCapacityExact(this.vertices[kind].capacityUnits());
    }
  }

  /** Copies a section's quads of one kind from memory to the graphics card. */
  void upload(ThoriumSection section, int kind) {
    long units = section.kindUnits[kind];
    long offset = section.kindOffset[kind];
    ByteBuffer data =
        section.ramCopy.slice((int) section.ramOffset[kind], (int) (units * Kind.unitBytes(kind)));
    if (!this.plainVertices) {
      this.quads[kind].upload(offset, data);
      this.writePages(section, kind, true);
      return;
    }
    this.vertices[kind].ensureCapacityExact(this.quads[kind].capacityUnits());
    if (Kind.isGrid(kind)) {
      this.materials.sync();
    }
    this.vertices[kind].uploadVertices(
        offset,
        new GpuBuffer.Quads(
            data.order(ByteOrder.nativeOrder()),
            new GpuBuffer.Quads.Shape(kind, section.kindDataUnits[kind]),
            origin(section),
            this.materials.entries()));
  }

  /**
   * Tells the shaders whose the pages are that a section's quads are in, or that they are nobody's.
   */
  void writePages(ThoriumSection section, int kind, boolean used) {
    if (this.plainVertices) {
      return;
    }
    long first = section.kindOffset[kind] / pageUnits(kind);
    int count = (int) (section.kindUnits[kind] / pageUnits(kind));
    int[] entries = new int[count * PAGE_ENTRY_INTS];
    if (used) {
      int[] origin = origin(section);
      Arrays.setAll(entries, i -> origin[i % PAGE_ENTRY_INTS]);
    }
    this.pages[kind].ensureCapacity(this.quads[kind].capacityBytes() / PAGE_BYTES);
    this.pages[kind].upload(first, entries);
  }

  private static int[] origin(ThoriumSection section) {
    return new int[] {
      section.minBlockX(), section.minBlockY(), section.minBlockZ(), (int) section.fadeStart
    };
  }
}
