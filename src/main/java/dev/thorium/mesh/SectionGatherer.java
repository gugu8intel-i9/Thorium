package dev.thorium.mesh;

import dev.thorium.world.SectionSnapshot;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Collects what the mesh kernels need from Minecraft's world and models. Used by one thread. */
final class SectionGatherer {
   private static final Direction[] DIRECTIONS = Direction.values();
   final SectionScan scan = new SectionScan();
   private final BlockStateTable table;
   private final BlockColors colors;
   private final ModelEncoder models;
   private final FluidGatherer fluids;
   private final IntBuilder cells = new IntBuilder();
   private final IntBuilder quads = new IntBuilder();
   private final float[] shade = new float[DIRECTIONS.length];
   private final Set<SpriteContents> animated = new ReferenceOpenHashSet<>();
   private final List<BlockStateModelPart> parts = new ArrayList<>();
   private final RandomSource random = RandomSource.create();
   private final MutableBlockPos pos = new MutableBlockPos();
   private SectionSnapshot snapshot;
   private boolean solidLeaves;
   private int build;
   private int quadsToEmit;

   SectionGatherer(BlockStateTable table, BlockColors colors, FluidStateModelSet fluidModels, ModelEncoder models) {
      this.table = table;
      this.colors = colors;
      this.models = models;
      this.fluids = new FluidGatherer(fluidModels, models);
   }

   /** Reads which blocks there are, and returns whether any can be drawn. */
   boolean read(SectionSnapshot section) {
      this.snapshot = section;
      return this.scan.read(section, this.table);
   }

   /** Gathers the blocks last read. Far chunks draw leaves solid: with only their outer layer kept, holes would show the sky. */
   MeshInput gather(int leaves) {
      this.solidLeaves = leaves == ThoriumMesher.OUTER_LEAVES_ONLY;
      this.build++;
      this.quadsToEmit = 0;
      this.cells.clear();
      this.quads.clear();
      this.animated.clear();
      this.fluids.start(this.snapshot, this.scan);
      CardinalLighting cardinal = this.snapshot.cardinalLighting();
      for (Direction direction : DIRECTIONS) {
         this.shade[direction.ordinal()] = cardinal.byFace(direction);
      }
      this.scan.visit(this.snapshot, leaves, this::block);
      return new MeshInput(
         this.cells.data,
         this.cells.size / MeshInput.CELL_INTS,
         this.quads.data,
         this.quads.size / MeshInput.QUAD_INTS,
         this.scan.flags,
         this.snapshot.light,
         this.shade,
         this.fluids.records().data,
         this.fluids.records().size / MeshInput.FLUID_INTS,
         this.fluids.groups(),
         this.fluids.heights()
      );
   }

   /** The most quads that the last gathered input can turn into. */
   int quadBound() {
      return this.quadsToEmit + this.fluids.records().size / MeshInput.FLUID_INTS * MeshInput.FLUID_QUADS;
   }

   SpriteContents[] animatedSprites() {
      return this.animated.isEmpty() ? ThoriumMesh.NO_SPRITES : this.animated.toArray(SpriteContents[]::new);
   }

   private void block(SectionScan.BlockPlace place, int visible) {
      int flags = this.scan.flags[place.index()];
      this.pos.set(this.snapshot.originX() + place.x() - 1, this.snapshot.originY() + place.y() - 1, this.snapshot.originZ() + place.z() - 1);
      if ((flags & BlockStateTable.HAS_MODEL) != 0) {
         this.model(place.index(), visible);
      }
      if ((flags & BlockStateTable.HAS_FLUID) != 0) {
         this.fluids.add(place, this.pos, this.animated);
      }
   }

   private void model(int index, int visible) {
      BlockStateModel model = this.table.model(this.scan.ids[index]);
      if (model == null) {
         return;
      }
      BlockState state = this.snapshot.states[index];
      this.random.setSeed(mixSeed(this.pos.getX(), this.pos.getY(), this.pos.getZ()));
      this.parts.clear();
      model.collectParts(this.random, this.parts);
      ModelEncoder.Variant variant = this.models.variant(this.parts, state.getLightEmission() > 0);
      if (variant.quadCount() == 0) {
         return;
      }
      if (!variant.addedTo(this.build)) {
         variant.addTo(this.build, this.quads.size / MeshInput.QUAD_INTS);
         this.quads.addAll(variant.quads(), 0, variant.quadInts());
         this.animated.addAll(variant.animated());
      }
      this.quadsToEmit += variant.quadCount();
      this.cell(index, visible, variant);
   }

   private void cell(int index, int visible, ModelEncoder.Variant variant) {
      BlockState state = this.snapshot.states[index];
      boolean solid = (this.scan.flags[index] & BlockStateTable.FORCE_OPAQUE) != 0 || this.solidLeaves && state.getBlock() instanceof LeavesBlock;
      Vec3 offset = state.getOffset(this.pos);
      this.cells.add(index);
      this.cells.add(visible);
      this.cells.add(variant.first());
      this.cells.add(variant.quadCount());
      this.cells.add(solid ? 1 : 0);
      this.cells.add(Float.floatToRawIntBits((float)offset.x));
      this.cells.add(Float.floatToRawIntBits((float)offset.y));
      this.cells.add(Float.floatToRawIntBits((float)offset.z));
      for (int slot = 0; slot < MeshInput.TINT_SLOTS; slot++) {
         this.cells.add(slot < variant.slots() ? this.tint(state, variant.tintIndex(slot)) : -1);
      }
   }

   private int tint(BlockState state, int tintIndex) {
      BlockTintSource source = this.colors.getTintSource(state, tintIndex);
      return source == null ? -1 : source.colorInWorld(state, this.snapshot, this.pos) | 0xFF000000;
   }

   /** Spreads a position evenly over all seeds, so that the random variant of neighbouring blocks differs. */
   private static long mixSeed(int x, int y, int z) {
      long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
      h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
      h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
      return h ^ h >>> 31;
   }
}
