package dev.thorium.mesh;

import static dev.thorium.mesh.CornerLighting.CORNERS;

/** The water and lava part of {@link MeshKernel}. */
final class FluidKernel {
  private static final float INSET = 0.001F;

  /** From this height on a neighbour counts ten times, like in Minecraft. */
  private static final float TALL = 0.8F;

  private static final float TALL_WEIGHT = 10.0F;

  /** In place of full opacity it tells the shader to show both sides. */
  private static final int DOUBLE_SIDED = 0xFE000000;

  private final MeshOutput output;
  private MeshInput in;
  private int at;
  private int x;
  private int y;
  private int z;
  private int group;
  private int layer;
  private int light;

  FluidKernel(MeshOutput output) {
    this.output = output;
  }

  /** Corners of one face: where they are in the block, and where on the texture. */
  private static final class Face {
    private final float[] x;
    private final float[] y;
    private final float[] z;
    private final float[] u;
    private final float[] v;

    Face(float[] x, float[] y, float[] z, float[] u, float[] v) {
      this.x = x;
      this.y = y;
      this.z = z;
      this.u = u;
      this.v = v;
    }
  }

  /**
   * One of the four sides: the corner it starts from, where it ends, and the water's height at
   * both.
   */
  private record Side(
      int dir, float x0, float z0, float x1, float z1, float height0, float height1) {}

  void add(MeshInput input, int fluid) {
    this.in = input;
    this.at = fluid;
    int index = this.in.fluids()[fluid];
    this.x = index % Grid.SIZE;
    this.y = index / Grid.ROWS;
    this.z = index / Grid.SIZE % Grid.SIZE;
    this.layer = this.in.fluids()[fluid + MeshInput.FLUID_LAYER];
    this.group = this.in.fluids()[fluid + MeshInput.FLUID_GROUP];
    int above = Grid.index(this.x, this.y + 1, this.z);
    int own = this.in.light()[index] & 0xFF;
    int over = this.in.light()[above] & 0xFF;
    this.light =
        VoxelLighting.flatLight(Math.max(own & 15, over & 15) | Math.max(own >> 4, over >> 4) << 4);

    float h00 = this.cornerHeight(-1, -1);
    float h10 = this.cornerHeight(1, -1);
    float h11 = this.cornerHeight(1, 1);
    float h01 = this.cornerHeight(-1, 1);
    if (this.in.fluids()[fluid + MeshInput.FLUID_TOP] != 0) {
      this.top(new float[] {h00, h01, h11, h10});
    }
    if (this.open(this.x, this.y - 1, this.z)) {
      this.bottom();
    }
    this.side(new Side(Dir.NORTH, 0.0F, 0.0F, 1.0F, 0.0F, h00, h10));
    this.side(new Side(Dir.SOUTH, 1.0F, 1.0F, 0.0F, 1.0F, h11, h01));
    this.side(new Side(Dir.WEST, 0.0F, 1.0F, 0.0F, 0.0F, h01, h00));
    this.side(new Side(Dir.EAST, 1.0F, 0.0F, 1.0F, 1.0F, h10, h11));
  }

  private boolean open(int nx, int ny, int nz) {
    int neighbor = Grid.index(nx, ny, nz);
    return this.in.fluidGroup()[neighbor] != this.group
        && (this.in.flags()[neighbor] & BlockStateTable.OPAQUE) == 0;
  }

  private float number(int field) {
    return Float.intBitsToFloat(this.in.fluids()[this.at + field]);
  }

  private void top(float[] heights) {
    float[] u = new float[CORNERS];
    float[] v = new float[CORNERS];
    for (int k = 0; k < CORNERS; k++) {
      u[k] = this.number(MeshInput.FLUID_TOP_UVS + k * 2);
      v[k] = this.number(MeshInput.FLUID_TOP_UVS + k * 2 + 1);
    }
    this.emit(
        Dir.UP,
        new Face(
            new float[] {0.0F, 0.0F, 1.0F, 1.0F},
            heights,
            new float[] {0.0F, 1.0F, 1.0F, 0.0F},
            u,
            v));
  }

  private void bottom() {
    float u0 = this.number(MeshInput.FLUID_STILL);
    float v0 = this.number(MeshInput.FLUID_STILL + 1);
    float u1 = this.number(MeshInput.FLUID_STILL + 2);
    float v1 = this.number(MeshInput.FLUID_STILL + 3);
    this.emit(
        Dir.DOWN,
        new Face(
            new float[] {0.0F, 1.0F, 1.0F, 0.0F},
            new float[] {INSET, INSET, INSET, INSET},
            new float[] {0.0F, 0.0F, 1.0F, 1.0F},
            new float[] {u0, u1, u1, u0},
            new float[] {v0, v0, v1, v1}));
  }

  private void side(Side side) {
    if (!this.open(this.x + Dir.DX[side.dir], this.y, this.z + Dir.DZ[side.dir])) {
      return;
    }
    float u0 = this.number(MeshInput.FLUID_FLOWING);
    float v0 = this.number(MeshInput.FLUID_FLOWING + 1);
    float u1 = u0 + (this.number(MeshInput.FLUID_FLOWING + 2) - u0) * 0.5F;
    float height = this.number(MeshInput.FLUID_FLOWING + 3) - v0;
    float bottom = v0 + height * 0.5F;
    this.emit(
        side.dir,
        new Face(
            new float[] {side.x0, side.x1, side.x1, side.x0},
            new float[] {side.height0, side.height1, 0.0F, 0.0F},
            new float[] {side.z0, side.z1, side.z1, side.z0},
            new float[] {u0, u1, u1, u0},
            new float[] {
              v0 + height * ((1.0F - side.height0) * 0.5F),
              v0 + height * ((1.0F - side.height1) * 0.5F),
              bottom,
              bottom
            }));
  }

  private void emit(int dir, Face face) {
    int color =
        VoxelLighting.shadeColor(
            this.in.fluids()[this.at + MeshInput.FLUID_COLOUR], this.in.shade()[dir]);
    if (this.layer == ThoriumMesh.TRANSLUCENT) {
      color = (color & 0xFFFFFF) | DOUBLE_SIDED;
    }
    IntBuilder out = this.output.frees[this.layer];
    float ox = this.x - 1;
    float oy = this.y - 1;
    float oz = this.z - 1;
    for (int k = 0; k < CORNERS; k++) {
      out.add(
          QuadFormat.encodePosition(ox + face.x[k])
              | QuadFormat.encodePosition(oy + face.y[k]) << 16);
      out.add(QuadFormat.encodePosition(oz + face.z[k]) | this.light << 16);
      out.add(color);
      out.add(QuadFormat.encodeUnorm(face.u[k]) | QuadFormat.encodeUnorm(face.v[k]) << 16);
    }
    if (this.layer == ThoriumMesh.TRANSLUCENT) {
      this.output.centroids.add(ox + MeshKernel.middle(face.x));
      this.output.centroids.add(oy + MeshKernel.middle(face.y));
      this.output.centroids.add(oz + MeshKernel.middle(face.z));
    }
  }

  /**
   * The average of the four cells that meet at a corner, or full if the fluid goes on above any of
   * them.
   */
  private float cornerHeight(int dx, int dz) {
    if (this.in.fluidGroup()[Grid.index(this.x, this.y + 1, this.z)] == this.group) {
      return 1.0F;
    }
    float sum = 0.0F;
    int count = 0;
    for (int i = 0; i < CORNERS; i++) {
      float height =
          this.cellHeight(this.x + (i / 2 == 0 ? 0 : dx), this.z + (i % 2 == 0 ? 0 : dz));
      if (height >= 1.0F) {
        return 1.0F;
      }
      if (!Float.isNaN(height)) {
        float weight = height >= TALL ? TALL_WEIGHT : 1.0F;
        sum += height * weight;
        count += (int) weight;
      }
    }
    return count == 0 ? this.number(MeshInput.FLUID_HEIGHT) : sum / count;
  }

  /** NaN for a solid block, which doesn't count. */
  private float cellHeight(int cx, int cz) {
    if (cx < 0 || cz < 0 || cx >= Grid.SIZE || cz >= Grid.SIZE) {
      return Float.NaN;
    }
    int cell = Grid.index(cx, this.y, cz);
    if (this.in.fluidGroup()[cell] != this.group) {
      return (this.in.flags()[cell] & BlockStateTable.OPAQUE) != 0 ? Float.NaN : 0.0F;
    }
    boolean covered =
        this.y + 1 < Grid.SIZE
            && this.in.fluidGroup()[Grid.index(cx, this.y + 1, cz)] == this.group;
    return covered ? 1.0F : this.in.fluidHeight()[cell];
  }
}
