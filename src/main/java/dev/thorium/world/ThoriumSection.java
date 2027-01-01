package dev.thorium.world;

import dev.thorium.mesh.MeshBounds;
import dev.thorium.mesh.ThoriumMesh;
import java.nio.ByteBuffer;
import java.util.List;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class ThoriumSection {
   /** Every pair of its sides can see each other. */
   public static final long ALL_VISIBLE = (1L << 36) - 1;
   public final long key;
   public final int x;
   public final int y;
   public final int z;
   public final ThoriumSection[] neighbors = new ThoriumSection[6];
   public int version;
   public int appliedVersion = -1;
   public boolean dirty = true;
   public boolean playerDirty;
   public boolean built;
   /** Built while a chunk next to it was missing: its edge changes when that chunk arrives. */
   public boolean builtEarly;
   /** Whether the uploaded mesh is the simple far version, and whether the camera's distance now asks for it. */
   public boolean lodBuilt;
   public boolean lodWanted;
   public long lastBuildMs;
   public long visibility = ALL_VISIBLE;
   public List<BlockEntity> blockEntities = List.of();
   public final long[] kindOffset = new long[]{-1L, -1L, -1L, -1L, -1L};
   public final long[] kindUnits = new long[5];
   public final long[] kindDataUnits = new long[5];
   public final long[] gridOffset = new long[2];
   public final int[][] gridDirCounts = new int[2][6];
   public final long[] freeOffset = new long[3];
   public final int[] freeQuads = new int[3];
   public int slot = -1;
   public int nativeSlot = -1;
   public ByteBuffer ramCopy;
   public final long[] ramOffset = new long[5];
   public long vramBytes;
   public int residencyFrame = -1;
   public long fadeStart;
   public float[] translucentCentroids;
   public long indexOffset = -1L;
   public int indexCount;
   public double sortX = Double.NaN;
   public double sortY;
   public double sortZ;
   public boolean sortQueued;
   /** Its see-through faces all lie in one level sheet (still water), so their order never shows. */
   public boolean flatTranslucent;
   public int visitedFrame = -1;
   public int seenStamp = -1;
   public long cullMask = 281474976710655L;
   public static final long ALL_GROUPS = 281474976710655L;
   public static final long HIDDEN = Long.MIN_VALUE;
   public int[][] gridGroupCounts = new int[2][48];
   public byte[] groupBoxes = MeshBounds.FULL_BOXES;
   public float[] allBox = MeshBounds.FULL_UNION;
   public SpriteContents[] animated = ThoriumMesh.NO_SPRITES;
   /** Solid faces (first word of each), drawn to find what is hidden behind them. */
   public int[] occluders = MeshBounds.NO_FACES;
   public int travelDirs;
   public int entryFace = -1;

   public ThoriumSection(int x, int y, int z) {
      this.x = x;
      this.y = y;
      this.z = z;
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

   public boolean hasGeometry() {
      return this.slot >= 0;
   }

   public int minBlockX() {
      return this.x << 4;
   }

   public int minBlockY() {
      return this.y << 4;
   }

   public int minBlockZ() {
      return this.z << 4;
   }
}
