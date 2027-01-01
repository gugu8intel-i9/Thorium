package dev.thorium.mesh;

import dev.thorium.render.SpriteAnimation;
import java.util.List;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Everything drawn of one section, ready to hand to the graphics card. */
public final class ThoriumMesh {
  static final int SOLID = 0;
  static final int CUTOUT = 1;
  public static final int TRANSLUCENT = 2;
  private static final int[] NO_INTS = new int[0];

  /** The number of one of Minecraft's layers here. */
  static int layer(ChunkSectionLayer layer) {
    return switch (layer) {
      case SOLID -> SOLID;
      case CUTOUT -> CUTOUT;
      case TRANSLUCENT -> TRANSLUCENT;
    };
  }

  public static final int GRID_INTS = 4;
  static final int VERTEX_INTS = 4;
  public static final int FREE_INTS = 16;
  public final int[][] grid = {NO_INTS, NO_INTS};
  final int[][] gridDirCounts = new int[2][6];
  public final int[][] free = {NO_INTS, NO_INTS, NO_INTS};
  public float[] translucentCentroids = new float[0];
  public final int[][] gridGroupCounts = new int[2][MeshBounds.GROUPS];
  public byte[] groupBoxes = MeshBounds.FULL_BOXES;
  public float[] allBox = MeshBounds.FULL_UNION;

  /** Solid faces merged by shape alone, for finding what they hide. */
  public int[] occluders = MeshBounds.NO_FACES;

  public int[] translucentOrder;

  /**
   * Whether every see-through face lies in one level plane: none can cover another, so any order
   * looks the same.
   */
  public boolean flatTranslucent() {
    int[] data = this.free[2];
    for (int i = 4; i < data.length; i += 4) {
      if (data[i] >>> 16 != data[0] >>> 16) {
        return false;
      }
    }

    return true;
  }

  public double sortX = Double.NaN;
  public double sortY;
  public double sortZ;
  public long visibility;
  public int mergeInput;
  public boolean lod;
  public int mergeOutput;
  public List<BlockEntity> blockEntities = List.of();

  /** The animated textures this piece may show. */
  public SpriteAnimation.Seen[] animated = NO_SPRITES;

  public static final SpriteAnimation.Seen[] NO_SPRITES = {};

  /** How many whole-block faces a layer has. */
  public int gridQuads(int layer) {
    return this.grid[layer].length / 4;
  }

  /** How many other faces a layer has. */
  public int freeQuads(int layer) {
    return this.free[layer].length / 16;
  }

  public boolean isEmpty() {
    return this.grid[0].length == 0
        && this.grid[1].length == 0
        && this.free[0].length == 0
        && this.free[1].length == 0
        && this.free[2].length == 0;
  }
}
