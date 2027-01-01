package dev.thorium.mesh;

import java.lang.foreign.MemorySegment;

/**
 * Everything the mesh kernels, in Rust and in Java, need to know about one section. Cells are the
 * blocks to draw, each pointing at its model's quads; quads and fluids are shared lists. Flags,
 * light and fluid tables cover the section and one block around it, by {@link Grid#index}.
 */
public final class MeshInput {
  private final Items items;
  private final Around around;
  private final float[] shade;

  /** What to draw: blocks, their models' quads, and water and lava. */
  record Items(IntBuilder cells, IntBuilder quads, IntBuilder fluids) {}

  /** What each cell of the section and the one block around it is like. */
  static final class Around {
    private final int[] flags;
    private final byte[] light;
    private final int[] fluidGroup;
    private final float[] fluidHeight;

    Around(int[] flags, byte[] light, int[] fluidGroup, float[] fluidHeight) {
      this.flags = flags;
      this.light = light;
      this.fluidGroup = fluidGroup;
      this.fluidHeight = fluidHeight;
    }
  }

  /** {@code shade} says how bright each of the six sides is. */
  MeshInput(Items items, Around around, float[] shade) {
    this.items = items;
    this.around = around;
    this.shade = shade;
  }

  /** The whole blocks, {@code CELL_INTS} each. */
  public int[] cells() {
    return this.items.cells.data;
  }

  /** How many whole blocks there are. */
  public int cellCount() {
    return this.items.cells.size / CELL_INTS;
  }

  /** The faces of the models used. */
  public int[] quads() {
    return this.items.quads.data;
  }

  /** How many faces those models have. */
  public int quadCount() {
    return this.items.quads.size / QUAD_INTS;
  }

  /** The water and lava, {@code FLUID_INTS} each. */
  public int[] fluids() {
    return this.items.fluids.data;
  }

  /** How many blocks have water or lava. */
  public int fluidCount() {
    return this.items.fluids.size / FLUID_INTS;
  }

  /** What {@link BlockStateTable} knows of each block. */
  public int[] flags() {
    return this.around.flags;
  }

  /** Each block's light: from the sky in the upper half, from blocks in the lower. */
  public byte[] light() {
    return this.around.light;
  }

  /** How bright one of the six directions is. */
  float shade(int dir) {
    return this.shade[dir];
  }

  /** How bright each of the six directions is. */
  public MemorySegment shades() {
    return MemorySegment.ofArray(this.shade);
  }

  /** Which kind of fluid each block has; 0 for none. */
  public int[] fluidGroup() {
    return this.around.fluidGroup;
  }

  /** How high the fluid in each block stands. */
  public float[] fluidHeight() {
    return this.around.fluidHeight;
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
