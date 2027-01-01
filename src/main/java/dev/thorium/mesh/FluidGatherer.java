package dev.thorium.mesh;

import dev.thorium.world.SectionSnapshot;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The water and lava part of {@link SectionGatherer}. */
final class FluidGatherer {
   private static final float[] CORNER_U = {0.0F, 0.0F, 1.0F, 1.0F};
   private static final float[] CORNER_V = {0.0F, 1.0F, 1.0F, 0.0F};
   private static final float QUARTER = 0.25F;
   private final FluidStateModelSet models;
   private final ModelEncoder sprites;
   private final Map<FluidState, Look> looks = new Reference2ObjectOpenHashMap<>();
   private final Reference2IntOpenHashMap<Fluid> groupIds = new Reference2IntOpenHashMap<>();
   private final IntBuilder records = new IntBuilder();
   private final int[] groups = new int[Grid.VOLUME];
   private final float[] heights = new float[Grid.VOLUME];
   private SectionSnapshot snapshot;
   private SectionScan scan;
   private boolean tableReady;

   FluidGatherer(FluidStateModelSet models, ModelEncoder sprites) {
      this.models = models;
      this.sprites = sprites;
   }

   private record Look(
      int layer, TextureAtlasSprite still, TextureAtlasSprite flowing, @Nullable BlockTintSource tintSource, int group, float height
   ) {
   }

   void start(SectionSnapshot section, SectionScan scanned) {
      this.snapshot = section;
      this.scan = scanned;
      this.tableReady = false;
      this.records.clear();
   }

   IntBuilder records() {
      return this.records;
   }

   int[] groups() {
      return this.groups;
   }

   float[] heights() {
      return this.heights;
   }

   void add(SectionScan.BlockPlace place, BlockPos pos, Set<SpriteContents> animated) {
      if (!this.tableReady) {
         this.fillTable();
      }
      BlockState state = this.snapshot.states[place.index()];
      Look look = this.look(state.getFluidState());
      ModelEncoder.noteAnimated(look.still, animated);
      ModelEncoder.noteAnimated(look.flowing, animated);
      int above = Grid.index(place.x(), place.y() + 1, place.z());
      boolean top = this.groups[above] != look.group && (this.scan.flags[above] & BlockStateTable.OPAQUE) == 0;
      int end = this.records.size + MeshInput.FLUID_INTS;
      this.records.add(place.index());
      this.records.add(look.layer);
      this.records.add(look.tintSource == null ? -1 : look.tintSource.colorInWorld(state, this.snapshot, pos) | 0xFF000000);
      this.records.add(look.group);
      this.records.add(Float.floatToRawIntBits(look.height));
      this.area(look.still);
      this.area(look.flowing);
      this.top(look, top ? state.getFluidState().getFlow(this.snapshot, pos) : Vec3.ZERO);
      this.records.add(top ? 1 : 0);
      while (this.records.size < end) {
         this.records.add(0);
      }
   }

   private void area(TextureAtlasSprite sprite) {
      this.records.add(Float.floatToRawIntBits(sprite.getU0()));
      this.records.add(Float.floatToRawIntBits(sprite.getV0()));
      this.records.add(Float.floatToRawIntBits(sprite.getU1()));
      this.records.add(Float.floatToRawIntBits(sprite.getV1()));
   }

   /** The texture of the surface, turned to the way it flows. */
   private void top(Look look, Vec3 flow) {
      boolean still = flow.x == 0.0 && flow.z == 0.0;
      TextureAtlasSprite sprite = still ? look.still : look.flowing;
      float angle = (float)Math.atan2(flow.z, flow.x) - (float)(Math.PI / 2);
      float sin = (float)Math.sin(angle) * QUARTER;
      float cos = (float)Math.cos(angle) * QUARTER;
      for (int k = 0; k < CornerLighting.CORNERS; k++) {
         float u = CORNER_U[k];
         float v = CORNER_V[k];
         if (!still) {
            float fromMiddleU = u * 2.0F - 1.0F;
            float fromMiddleV = v * 2.0F - 1.0F;
            u = 0.5F + fromMiddleU * cos - fromMiddleV * sin;
            v = 0.5F + fromMiddleU * sin + fromMiddleV * cos;
         }
         this.records.add(Float.floatToRawIntBits(sprite.getU(u)));
         this.records.add(Float.floatToRawIntBits(sprite.getV(v)));
      }
   }

   private void fillTable() {
      this.tableReady = true;
      for (int i = 0; i < Grid.VOLUME; i++) {
         if ((this.scan.flags[i] & BlockStateTable.HAS_FLUID) == 0) {
            this.groups[i] = 0;
         } else {
            Look look = this.look(this.snapshot.states[i].getFluidState());
            this.groups[i] = look.group;
            this.heights[i] = look.height;
         }
      }
   }

   private Look look(FluidState fluid) {
      return this.looks.computeIfAbsent(fluid, this::createLook);
   }

   private Look createLook(FluidState fluid) {
      FluidModel model = this.models.get(fluid);
      TextureAtlasSprite still = model.stillMaterial().sprite();
      TextureAtlasSprite flowing = model.flowingMaterial().sprite();
      this.sprites.spriteId(still);
      this.sprites.spriteId(flowing);
      Fluid kind = fluid.getType() instanceof FlowingFluid flow ? flow.getSource().getType() : fluid.getType();
      int group = this.groupIds.computeIfAbsent(kind, added -> this.groupIds.size() + 1);
      return new Look(model.layer().ordinal(), still, flowing, model.tintSource(), group, fluid.getOwnHeight());
   }
}
