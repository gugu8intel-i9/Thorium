package dev.thorium.mesh;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public final class BlockStateTable {
   public static final int AIR = 1;
   public static final int OPAQUE = 2;
   public static final int HAS_MODEL = 4;
   public static final int HAS_FLUID = 8;
   public static final int CULL_ONLY = 16;
   public static final int FORCE_OPAQUE = 32;
   public static final int AO_OCCLUDER = 64;
   private final BlockStateModelSet models;
   private final boolean cutoutLeaves;
   private final int[] flags;
   private final byte[] fullFaces;
   private final BlockStateModel[] modelCache;

   public BlockStateTable(BlockStateModelSet models, boolean cutoutLeaves) {
      this.models = models;
      this.cutoutLeaves = cutoutLeaves;
      int size = Block.BLOCK_STATE_REGISTRY.size();
      this.flags = new int[size];
      this.fullFaces = new byte[size];
      this.modelCache = new BlockStateModel[size];

      for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
         int id = Block.BLOCK_STATE_REGISTRY.getId(state);
         if (id >= 0 && id < size) {
            this.compute(id, state);
         }
      }
   }

   public static int id(BlockState state) {
      return Block.BLOCK_STATE_REGISTRY.getId(state);
   }

   public int flags(int id) {
      return this.flags[id];
   }

   public int fullFaces(int id) {
      return this.fullFaces[id];
   }

   @Nullable
   public BlockStateModel model(int id) {
      return this.modelCache[id];
   }

   private void compute(int id, BlockState state) {
      int value = 0;
      int faces = 0;
      if (state.isAir()) {
         value |= AIR;
      }

      if (state.isSolidRender()) {
         value |= OPAQUE;
      }

      if (state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) {
         value |= AO_OCCLUDER;
      }

      if (!state.getFluidState().isEmpty()) {
         value |= HAS_FLUID;
      }

      if (state.canOcclude()) {
         for (Direction direction : Direction.values()) {
            VoxelShape shape = state.getFaceOcclusionShape(direction);
            if (shape == Shapes.block() || Block.isFaceFull(shape, direction)) {
               faces |= 1 << direction.ordinal();
            }
         }
      }

      BlockStateModel model = null;
      if (state.getRenderShape() == RenderShape.MODEL) {
         model = this.models.get(state);
         value |= HAS_MODEL;
         if (isCullOnly(model)) {
            value |= CULL_ONLY;
         }

         if (!this.cutoutLeaves && state.getBlock() instanceof LeavesBlock) {
            value |= FORCE_OPAQUE;
         }
      }

      this.fullFaces[id] = (byte)faces;
      this.modelCache[id] = model;
      this.flags[id] = value;
   }

   private static boolean isCullOnly(BlockStateModel model) {
      List<BlockStateModelPart> parts = new ArrayList<>();
      model.collectParts(RandomSource.create(0L), parts);

      for (BlockStateModelPart part : parts) {
         if (!part.getQuads(null).isEmpty()) {
            return false;
         }
      }

      return true;
   }
}
