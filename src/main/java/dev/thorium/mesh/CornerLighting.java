package dev.thorium.mesh;

import java.util.Arrays;

/** Light and shading at the four corners of a block face. */
final class CornerLighting {
  static final int CORNERS = 4;
  private static final int FULL = 3;
  private static final int[] SIDE_U = {-1, 1, 1, -1};
  private static final int[] SIDE_V = {-1, -1, 1, 1};
  final int[] light = new int[CORNERS];
  final int[] ao = new int[CORNERS];

  void flat(int cellLight) {
    Arrays.fill(this.light, VoxelLighting.flatLight(cellLight & 0xFF));
    Arrays.fill(this.ao, FULL);
  }

  /** Blends the light of the cells around each corner of the face that looks into this cell. */
  void smooth(MeshInput in, int dir, int[] cell) {
    for (int c = 0; c < CORNERS; c++) {
      int[] alongU = step(cell, Dir.U[dir], SIDE_U[c]);
      int[] around = {
        index(alongU),
        index(step(cell, Dir.V[dir], SIDE_V[c])),
        index(step(alongU, Dir.V[dir], SIDE_V[c]))
      };
      this.blend(in, c, index(cell), around);
    }
  }

  private static int[] step(int[] cell, int[] way, int length) {
    return new int[] {
      cell[0] + way[0] * length, cell[1] + way[1] * length, cell[2] + way[2] * length
    };
  }

  private void blend(MeshInput in, int corner, int center, int[] around) {
    boolean[] solid = new boolean[around.length];
    boolean[] shades = new boolean[around.length];
    int[] lights = new int[around.length];
    for (int i = 0; i < around.length; i++) {
      solid[i] = (in.flags()[around[i]] & BlockStateTable.OPAQUE) != 0;
      shades[i] = (in.flags()[around[i]] & BlockStateTable.AO_OCCLUDER) != 0;
      lights[i] = in.light()[around[i]] & 0xFF;
    }
    this.ao[corner] = VoxelLighting.aoLevel(shades[0], shades[1], shades[2]);
    this.light[corner] = VoxelLighting.cornerLight(in.light()[center] & 0xFF, lights, solid);
  }

  void emit(int emission) {
    for (int c = 0; c < CORNERS; c++) {
      this.light[c] = VoxelLighting.withEmission(this.light[c], emission);
    }
  }

  boolean uniform() {
    for (int c = 1; c < CORNERS; c++) {
      if (this.light[c] != this.light[0] || this.ao[c] != this.ao[0]) {
        return false;
      }
    }
    return true;
  }

  boolean flipped() {
    return VoxelLighting.flipDiagonal(this.ao[0], this.ao[1], this.ao[2], this.ao[3]);
  }

  int packedAo() {
    return this.ao[0] | this.ao[1] << 2 | this.ao[2] << 4 | this.ao[3] << 6;
  }

  int lightBetween(float[] weights) {
    float block = 0.0F;
    float sky = 0.0F;
    for (int c = 0; c < CORNERS; c++) {
      block += weights[c] * (this.light[c] & 0xFF);
      sky += weights[c] * (this.light[c] >> 8);
    }
    return Math.round(block) | Math.round(sky) << 8;
  }

  float brightnessBetween(float[] weights) {
    float brightness = 0.0F;
    for (int c = 0; c < CORNERS; c++) {
      brightness += weights[c] * VoxelLighting.AO_BRIGHTNESS[this.ao[c]];
    }
    return brightness;
  }

  private static int index(int[] cell) {
    return Grid.index(inside(cell[0]), inside(cell[1]), inside(cell[2]));
  }

  private static int inside(int value) {
    return Math.clamp(value, 0, Grid.SIZE - 1);
  }
}
