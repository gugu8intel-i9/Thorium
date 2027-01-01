package dev.thorium.mesh;

import dev.thorium.world.SectionSnapshot;
import java.util.Arrays;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * Finds the blocks of a section worth drawing and which of their sides can be seen. Works on whole rows at once: each row
 * of blocks along x is one int with a bit for each block.
 */
final class SectionScan {
   private static final Direction[] DIRECTIONS = Direction.values();
   private static final int SIDES = DIRECTIONS.length;
   private static final int INTERIOR = 0x1FFFE;
   private static final int CACHE = 4096;
   private static final int CACHE_SHIFT = 52;
   private static final long SPREAD = 0x9E3779B97F4A7C15L;
   final int[] ids = new int[Grid.VOLUME];
   final int[] flags = new int[Grid.VOLUME];
   /** For each side, the blocks that fully cover it. */
   private final int[][] fullRows = new int[SIDES][Grid.ROWS];
   private final int[] renderRows = new int[Grid.ROWS];
   private final int[] cullOnlyRows = new int[Grid.ROWS];
   private final int[] opaqueRows = new int[Grid.ROWS];
   private final int[] hidden = new int[SIDES];
   private final int[] freeRows = new int[BitVisGraph.ROWS];
   private final long[] faceKeys = new long[CACHE];
   private final boolean[] faceVisible = new boolean[CACHE];

   /** Called for each block to draw, with a bit for each side that can be seen. */
   interface Visitor {
      void block(BlockPlace place, int visible);
   }

   /** A block by its place in the section, counted with the one block of edge around it. */
   record BlockPlace(int index, int x, int y, int z) {
   }

   /** Returns whether there is anything to draw. */
   boolean read(SectionSnapshot snapshot, BlockStateTable table) {
      for (int[] rows : this.fullRows) {
         Arrays.fill(rows, 0);
      }
      Arrays.fill(this.renderRows, 0);
      Arrays.fill(this.cullOnlyRows, 0);
      Arrays.fill(this.opaqueRows, 0);
      BlockState lastState = null;
      int id = 0;
      for (int i = 0; i < Grid.VOLUME; i++) {
         BlockState state = snapshot.states[i];
         if (state != lastState) {
            id = BlockStateTable.id(state);
            lastState = state;
         }
         this.ids[i] = id;
         this.flags[i] = table.flags(id);
         this.mark(i / Grid.SIZE, 1 << i % Grid.SIZE, this.flags[i], table.fullFaces(id));
      }
      return this.hasBlocksToDraw();
   }

   private void mark(int row, int bit, int flag, int faces) {
      if ((flag & BlockStateTable.OPAQUE) != 0) {
         this.opaqueRows[row] |= bit;
      }
      if ((flag & (BlockStateTable.HAS_MODEL | BlockStateTable.HAS_FLUID)) != 0) {
         this.renderRows[row] |= bit;
      }
      if ((flag & BlockStateTable.CULL_ONLY) != 0 && (flag & BlockStateTable.HAS_FLUID) == 0) {
         this.cullOnlyRows[row] |= bit;
      }
      for (int left = faces; left != 0; left &= left - 1) {
         this.fullRows[Integer.numberOfTrailingZeros(left)][row] |= bit;
      }
   }

   private boolean hasBlocksToDraw() {
      for (int y = 1; y < Grid.SIZE - 1; y++) {
         for (int z = 1; z < Grid.SIZE - 1; z++) {
            if ((this.renderRows[Grid.row(y, z)] & INTERIOR) != 0) {
               return true;
            }
         }
      }
      return false;
   }

   /** The blocks that can be seen through, for working out which sides of the section see each other. */
   int[] freeRows() {
      for (int i = 0; i < this.freeRows.length; i++) {
         int row = Grid.row(i / BitVisGraph.SIZE + 1, i % BitVisGraph.SIZE + 1);
         this.freeRows[i] = (~this.opaqueRows[row] & INTERIOR) >> 1;
      }
      return this.freeRows;
   }

   /** Visits the blocks that aren't fully covered. */
   void visit(SectionSnapshot snapshot, int leaves, Visitor visitor) {
      for (int y = 1; y < Grid.SIZE - 1; y++) {
         for (int z = 1; z < Grid.SIZE - 1; z++) {
            int row = Grid.row(y, z);
            int left = this.renderRows[row] & INTERIOR;
            if (left != 0) {
               left &= ~(this.findHidden(y, z) & this.cullOnlyRows[row]);
            }
            for (; left != 0; left &= left - 1) {
               int x = Integer.numberOfTrailingZeros(left);
               BlockPlace place = new BlockPlace(row * Grid.SIZE + x, x, y, z);
               boolean model = (this.flags[place.index] & BlockStateTable.HAS_MODEL) != 0;
               visitor.block(place, model ? this.visibleSides(snapshot, place, leaves) : 0);
            }
         }
      }
   }

   /** Fills {@link #hidden} for a row and returns the blocks that are hidden on every side. */
   private int findHidden(int y, int z) {
      int row = Grid.row(y, z);
      this.hidden[Dir.DOWN] = this.fullRows[Dir.UP][Grid.row(y - 1, z)];
      this.hidden[Dir.UP] = this.fullRows[Dir.DOWN][Grid.row(y + 1, z)];
      this.hidden[Dir.NORTH] = this.fullRows[Dir.SOUTH][Grid.row(y, z - 1)];
      this.hidden[Dir.SOUTH] = this.fullRows[Dir.NORTH][Grid.row(y, z + 1)];
      this.hidden[Dir.WEST] = this.fullRows[Dir.EAST][row] << 1;
      this.hidden[Dir.EAST] = this.fullRows[Dir.WEST][row] >>> 1;
      int all = -1;
      for (int side : this.hidden) {
         all &= side;
      }
      return all;
   }

   private int visibleSides(SectionSnapshot snapshot, BlockPlace at, int leaves) {
      BlockState state = snapshot.states[at.index];
      boolean isLeaves = leaves != 0 && state.getBlock() instanceof LeavesBlock;
      int visible = 0;
      for (int d = 0; d < SIDES; d++) {
         if ((this.hidden[d] >>> at.x & 1) == 0) {
            int next = Grid.index(at.x + Dir.DX[d], at.y + Dir.DY[d], at.z + Dir.DZ[d]);
            boolean open = (this.flags[next] & BlockStateTable.AIR) != 0 || this.shouldRenderFace(snapshot, at.index, next, d);
            if (open && !(isLeaves && behindLeaves(snapshot, at, d, leaves))) {
               visible |= 1 << d;
            }
         }
      }
      return visible;
   }

   /**
    * Smart leaves: a leaf face that looks into another leaf block is skipped when that block is itself backed by leaves
    * (mode 1), or always (mode 2). Tree tops keep their outside look while most hidden faces inside them go away.
    */
   private static boolean behindLeaves(SectionSnapshot snapshot, BlockPlace at, int d, int mode) {
      int nx = at.x + Dir.DX[d];
      int ny = at.y + Dir.DY[d];
      int nz = at.z + Dir.DZ[d];
      if (!(snapshot.states[Grid.index(nx, ny, nz)].getBlock() instanceof LeavesBlock)) {
         return false;
      }
      if (mode == ThoriumMesher.OUTER_LEAVES_ONLY) {
         return true;
      }
      int bx = nx + Dir.DX[d];
      int by = ny + Dir.DY[d];
      int bz = nz + Dir.DZ[d];
      if (!Grid.contains(bx, by, bz)) {
         return false;
      }
      BlockState behind = snapshot.states[Grid.index(bx, by, bz)];
      return behind.getBlock() instanceof LeavesBlock || behind.canOcclude();
   }

   private boolean shouldRenderFace(SectionSnapshot snapshot, int from, int to, int dir) {
      long key = Long.MIN_VALUE | (long)this.ids[from] << 32 | (long)this.ids[to] << 3 | dir;
      int slot = (int)(key * SPREAD >>> CACHE_SHIFT);
      if (this.faceKeys[slot] != key) {
         this.faceKeys[slot] = key;
         this.faceVisible[slot] = Block.shouldRenderFace(snapshot.states[from], snapshot.states[to], DIRECTIONS[dir]);
      }
      return this.faceVisible[slot];
   }
}
