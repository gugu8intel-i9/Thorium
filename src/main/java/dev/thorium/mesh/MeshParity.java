package dev.thorium.mesh;

import static dev.thorium.mesh.CornerLighting.CORNERS;

import dev.thorium.nativebridge.NativeCore;
import java.util.Arrays;
import java.util.Random;
import org.jspecify.annotations.Nullable;

/**
 * Checks at startup, on made-up sections, that the Rust kernel gives exactly what the Java one
 * does.
 */
public final class MeshParity {
  private static final int ROUNDS = 24;
  private static final int AXES = 3;
  private static final int SIDES = 6;
  private static final int INNER = 16;
  private static final int SPRITES = 40;
  private static final int MAX_LIGHT = 16;
  private static final float SOURCE_HEIGHT = 8.0F / 9.0F;
  private static final float[] SHADE = {0.5F, 1.0F, 0.8F, 0.8F, 0.6F, 0.6F};
  private static final int SOLID_BLOCK = BlockStateTable.OPAQUE | BlockStateTable.AO_OCCLUDER;
  private final Random random;
  private int quadsToEmit;

  private MeshParity(long seed) {
    this.random = new Random(seed);
  }

  /** The name of what differs, or null if nothing does. */
  @Nullable
  public static String checkKernel(NativeCore core, long seed) {
    MeshParity maker = new MeshParity(seed);
    MeshKernel kernel = new MeshKernel();
    for (int round = 0; round < ROUNDS; round++) {
      MeshInput input = maker.section();
      int[] javaOut = new int[MeshOutput.bound(maker.quadsToEmit)];
      int[] nativeOut = new int[javaOut.length];
      int javaSize = kernel.run(input, javaOut);
      int nativeSize = core.meshBlocks(input, nativeOut, false);
      if (javaSize != nativeSize
          || !Arrays.equals(javaOut, 0, javaSize, nativeOut, 0, nativeSize)) {
        return "mesh kernel";
      }
    }
    return null;
  }

  private boolean oneIn(int chances) {
    return this.random.nextInt(chances) == 0;
  }

  private int number(float value) {
    return Float.floatToRawIntBits(value);
  }

  private int color() {
    return this.oneIn(3) ? -1 : 0xFF000000 | this.random.nextInt(0x1000000);
  }

  private int innerBlock() {
    return Grid.index(
        1 + this.random.nextInt(INNER),
        1 + this.random.nextInt(INNER),
        1 + this.random.nextInt(INNER));
  }

  private MeshInput section() {
    this.quadsToEmit = 0;
    byte[] light = new byte[Grid.VOLUME];
    this.random.nextBytes(light);
    int[] flags = this.random.ints(Grid.VOLUME, 0, 10).map(MeshParity::flagsOf).toArray();
    int[] groups = new int[Grid.VOLUME];
    float[] heights = new float[Grid.VOLUME];
    for (int i = 0; i < Grid.VOLUME; i++) {
      if ((flags[i] & BlockStateTable.OPAQUE) == 0 && this.oneIn(3)) {
        groups[i] = 1 + this.random.nextInt(2);
        heights[i] = this.oneIn(4) ? SOURCE_HEIGHT : this.random.nextFloat();
      }
    }
    int[] quads = new int[(40 + this.random.nextInt(60)) * MeshInput.QUAD_INTS];
    for (int at = 0; at < quads.length; at += MeshInput.QUAD_INTS) {
      this.fillQuad(quads, at);
    }
    int[] cells = this.cells(50 + this.random.nextInt(300), quads.length / MeshInput.QUAD_INTS);
    int[] fluids = this.fluids(20 + this.random.nextInt(100), groups, heights);
    return new MeshInput(
        new MeshInput.Items(new IntBuilder(cells), new IntBuilder(quads), new IntBuilder(fluids)),
        new MeshInput.Around(flags, light, groups, heights),
        SHADE);
  }

  private static int flagsOf(int kind) {
    if (kind < 3) {
      return SOLID_BLOCK;
    }
    return kind == 3 ? BlockStateTable.AO_OCCLUDER : BlockStateTable.AIR;
  }

  private void fillQuad(int[] quads, int at) {
    int dir = this.random.nextInt(SIDES);
    boolean full = !this.oneIn(3);
    final boolean aligned = !this.oneIn(5);
    float plane = this.oneIn(3) ? this.random.nextFloat() : 0.5F;
    if (full) {
      plane = dir % 2;
    }
    final int styles = this.random.nextInt(8) * MeshInput.SMOOTH;
    quads[at] = this.oneIn(3) ? MeshInput.NO_CULL : dir;
    quads[at + MeshInput.QUAD_DIR] = dir;
    quads[at + MeshInput.QUAD_LAYER] = this.random.nextInt(3);
    quads[at + MeshInput.QUAD_FLAGS] = styles | (aligned ? MeshInput.ALIGNED : 0);
    quads[at + MeshInput.QUAD_TINT] = this.random.nextInt(MeshInput.TINT_SLOTS);
    quads[at + MeshInput.QUAD_SPRITE] = this.random.nextInt(SPRITES);
    quads[at + MeshInput.QUAD_TRANSFORM] =
        full && this.random.nextBoolean() ? this.random.nextInt(8) : -1;
    quads[at + MeshInput.QUAD_EMISSION] = this.oneIn(4) ? this.random.nextInt(MAX_LIGHT) : 0;
    quads[at + MeshInput.QUAD_PLANE] = this.number(plane);
    this.fillCorners(quads, at, full);
    if (aligned) {
      int axis = Dir.axis(dir);
      for (int k = 0; k < CORNERS; k++) {
        quads[at + MeshInput.QUAD_POSITIONS + k * AXES + axis] = this.number(plane);
      }
    }
  }

  private void fillCorners(int[] quads, int at, boolean full) {
    int dir = quads[at + MeshInput.QUAD_DIR];
    for (int k = 0; k < CORNERS; k++) {
      float[] corner = {this.random.nextFloat(), this.random.nextFloat(), this.random.nextFloat()};
      if (full) {
        corner[Dir.along(Dir.U[dir])] = k == 1 || k == 2 ? 1.0F : 0.0F;
        corner[Dir.along(Dir.V[dir])] = k < 2 ? 0.0F : 1.0F;
      }
      for (int axis = 0; axis < AXES; axis++) {
        quads[at + MeshInput.QUAD_POSITIONS + k * AXES + axis] = this.number(corner[axis]);
      }
    }
    for (int i = 0; i < CORNERS * 2; i++) {
      quads[at + MeshInput.QUAD_UVS + i] = this.number(this.random.nextFloat());
    }
  }

  private int[] cells(int count, int quadCount) {
    int[] cells = new int[count * MeshInput.CELL_INTS];
    for (int at = 0; at < cells.length; at += MeshInput.CELL_INTS) {
      int first = this.random.nextInt(quadCount);
      int used = 1 + this.random.nextInt(Math.min(8, quadCount - first));
      this.quadsToEmit += used;
      cells[at] = this.innerBlock();
      cells[at + MeshInput.CELL_VISIBLE] = this.random.nextInt(1 << SIDES);
      cells[at + MeshInput.CELL_FIRST] = first;
      cells[at + MeshInput.CELL_COUNT] = used;
      cells[at + MeshInput.CELL_SOLID] = this.oneIn(6) ? 1 : 0;
      if (this.oneIn(5)) {
        cells[at + MeshInput.CELL_OFFSET] = this.number((this.random.nextFloat() - 0.5F) * 0.5F);
        cells[at + MeshInput.CELL_OFFSET + 1] = this.number(-this.random.nextFloat() * 0.2F);
        cells[at + MeshInput.CELL_OFFSET + 2] =
            this.number((this.random.nextFloat() - 0.5F) * 0.5F);
      }
      for (int slot = 0; slot < MeshInput.TINT_SLOTS; slot++) {
        cells[at + MeshInput.CELL_TINTS + slot] = this.color();
      }
    }
    return cells;
  }

  private int[] fluids(int count, int[] groups, float[] heights) {
    int[] fluids = new int[count * MeshInput.FLUID_INTS];
    this.quadsToEmit += count * MeshInput.FLUID_QUADS;
    for (int at = 0; at < fluids.length; at += MeshInput.FLUID_INTS) {
      int index = this.innerBlock();
      groups[index] = 1 + this.random.nextInt(2);
      fluids[at] = index;
      fluids[at + MeshInput.FLUID_LAYER] =
          this.random.nextBoolean() ? ThoriumMesh.TRANSLUCENT : ThoriumMesh.SOLID;
      fluids[at + MeshInput.FLUID_COLOUR] = this.color();
      fluids[at + MeshInput.FLUID_GROUP] = groups[index];
      fluids[at + MeshInput.FLUID_HEIGHT] = this.number(heights[index]);
      for (int field = MeshInput.FLUID_STILL; field < MeshInput.FLUID_TOP; field++) {
        fluids[at + field] = this.number(this.random.nextFloat());
      }
      fluids[at + MeshInput.FLUID_TOP] = this.random.nextInt(2);
    }
    return fluids;
  }
}
