package dev.thorium.world;

import dev.thorium.mesh.MeshBounds;
import dev.thorium.mesh.ThoriumMesh;
import dev.thorium.render.SpriteAnimation;
import java.nio.ByteBuffer;
import java.util.List;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/** One 16 by 16 by 16 piece of the world, and where its mesh is. */
public final class ThoriumSection {
  /** Every pair of its sides can see each other. */
  static final long ALL_VISIBLE = (1L << 36) - 1;

  private static final ThoriumMesh UNBUILT = new ThoriumMesh();
  public final long key;
  public final int chunkX;
  public final int sectionY;
  public final int chunkZ;
  final ThoriumSection[] neighbors = new ThoriumSection[6];
  public int version;
  int appliedVersion = -1;
  boolean dirty = true;
  boolean playerDirty;
  public boolean built;

  /** Built while a chunk next to it was missing: its edge changes when that chunk arrives. */
  public boolean builtEarly;

  /**
   * Whether the uploaded mesh is the simple far version, and whether the camera's distance now asks
   * for it.
   */
  boolean lodBuilt;

  boolean lodWanted;
  long lastBuildMs;
  public long visibility = ALL_VISIBLE;
  public List<BlockEntity> blockEntities = List.of();
  public final long[] kindOffset = new long[] {-1L, -1L, -1L, -1L, -1L};
  public final long[] kindUnits = new long[5];
  public final long[] kindDataUnits = new long[5];
  public final int[] freeQuads = new int[3];
  public int slot = -1;
  int nativeSlot = -1;
  public ByteBuffer ramCopy;
  public final long[] ramOffset = new long[5];
  public long ramBytes;
  public int residencyFrame = -1;
  public long fadeStart;
  public float[] translucentCentroids;
  public long indexOffset = -1L;
  public int indexCount;
  public double sortX = Double.NaN;
  public double sortY;
  public double sortZ;
  boolean sortQueued;

  /** Its see-through faces all lie in one level sheet (still water), so their order never shows. */
  public boolean flatTranslucent;

  int visitedFrame = -1;
  int seenStamp = -1;
  public long cullMask = 281474976710655L;
  public static final long ALL_GROUPS = 281474976710655L;
  public static final long HIDDEN = Long.MIN_VALUE;
  public int[][] gridGroupCounts = new int[2][48];
  public byte[] groupBoxes = MeshBounds.FULL_BOXES;
  public float[] allBox = UNBUILT.allBox;
  public SpriteAnimation.Seen[] animated = ThoriumMesh.NO_SPRITES;

  /** Solid faces (first word of each), drawn to find what is hidden behind them. */
  public int[] occluders = MeshBounds.NO_FACES;

  int travelDirs;
  int entryFace = -1;

  ThoriumSection(int x, int y, int z) {
    this.chunkX = x;
    this.sectionY = y;
    this.chunkZ = z;
    this.key = SectionPos.asLong(x, y, z);
  }

  void take(ThoriumMesh mesh) {
    this.visibility = mesh.visibility;
    this.gridGroupCounts = mesh.gridGroupCounts;
    this.groupBoxes = mesh.groupBoxes;
    this.allBox = mesh.allBox;
    this.occluders = mesh.occluders;
    this.blockEntities = mesh.blockEntities;
    this.animated = mesh.animated;
    this.flatTranslucent = mesh.flatTranslucent();
    this.lodBuilt = mesh.lod;
  }

  /** Whether anything of it can be drawn. */
  public boolean hasGeometry() {
    return this.slot >= 0;
  }

  /** Its lowest block's x. */
  public int minBlockX() {
    return this.chunkX << 4;
  }

  /** Its lowest block's y. */
  public int minBlockY() {
    return this.sectionY << 4;
  }

  /** Its lowest block's z. */
  public int minBlockZ() {
    return this.chunkZ << 4;
  }
}
