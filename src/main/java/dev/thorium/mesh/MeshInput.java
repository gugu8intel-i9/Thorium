package dev.thorium.mesh;

/**
 * Everything the mesh kernels, in Rust and in Java, need to know about one section. Cells are the
 * blocks to draw, each pointing at its model's quads; quads and fluids are shared lists. Flags,
 * light and fluid tables cover the section and one block around it, by {@link Grid#index}.
 */
public final class MeshInput {
  private final int[] cells;
  private final int cellCount;
  private final int[] quads;
  private final int quadCount;
  private final int[] flags;
  private final byte[] light;
  private final float[] shade;
  private final int[] fluids;
  private final int fluidCount;
  private final int[] fluidGroup;
  private final float[] fluidHeight;

  public MeshInput(
      int[] cells,
      int cellCount,
      int[] quads,
      int quadCount,
      int[] flags,
      byte[] light,
      float[] shade,
      int[] fluids,
      int fluidCount,
      int[] fluidGroup,
      float[] fluidHeight) {
    this.cells = cells;
    this.cellCount = cellCount;
    this.quads = quads;
    this.quadCount = quadCount;
    this.flags = flags;
    this.light = light;
    this.shade = shade;
    this.fluids = fluids;
    this.fluidCount = fluidCount;
    this.fluidGroup = fluidGroup;
    this.fluidHeight = fluidHeight;
  }

  public int[] cells() {
    return this.cells;
  }

  public int cellCount() {
    return this.cellCount;
  }

  public int[] quads() {
    return this.quads;
  }

  public int quadCount() {
    return this.quadCount;
  }

  public int[] flags() {
    return this.flags;
  }

  public byte[] light() {
    return this.light;
  }

  public float[] shade() {
    return this.shade;
  }

  public int[] fluids() {
    return this.fluids;
  }

  public int fluidCount() {
    return this.fluidCount;
  }

  public int[] fluidGroup() {
    return this.fluidGroup;
  }

  public float[] fluidHeight() {
    return this.fluidHeight;
  }

  static final int CELL_INTS = 16;
  static final int CELL_VISIBLE = 1;
  static final int CELL_FIRST = 2;
  static final int CELL_COUNT = 3;
  static final int CELL_SOLID = 4;
  static final int CELL_OFFSET = 5;
  static final int CELL_TINTS = 8;
  static final int TINT_SLOTS = 8;

  static final int QUAD_INTS = 32;
  static final int QUAD_DIR = 1;
  static final int QUAD_LAYER = 2;
  static final int QUAD_FLAGS = 3;
  static final int QUAD_TINT = 4;
  static final int QUAD_SPRITE = 5;
  static final int QUAD_TRANSFORM = 6;
  static final int QUAD_EMISSION = 7;
  static final int QUAD_PLANE = 8;
  static final int QUAD_POSITIONS = 9;
  static final int QUAD_UVS = 21;

  /** The side of a quad that no neighbour can hide. */
  static final int NO_CULL = 6;

  static final int ALIGNED = 1;
  static final int SMOOTH = 2;
  static final int SHADED = 4;
  static final int TINTED = 8;

  static final int FLUID_INTS = 24;
  static final int FLUID_LAYER = 1;
  static final int FLUID_COLOUR = 2;
  static final int FLUID_GROUP = 3;
  static final int FLUID_HEIGHT = 4;
  static final int FLUID_STILL = 5;
  static final int FLUID_FLOWING = 9;
  static final int FLUID_TOP_UVS = 13;
  static final int FLUID_TOP = 21;
  static final int FLUID_QUADS = 6;
}
