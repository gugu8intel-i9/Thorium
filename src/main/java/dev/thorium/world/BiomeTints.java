package dev.thorium.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/** Grass, leaf and water colours of a section and one block around it, blurred between biomes like Minecraft does. */
final class BiomeTints {
   private static final int SIZE = 18;
   /** Layers asked for more often than this are worked out whole. */
   private static final int LAYER_AFTER_ASKS = 16;
   private static final ThreadLocal<Sums> SUMS = ThreadLocal.withInitial(Sums::new);
   private final ClientLevel level;
   private final int minX;
   private final int minY;
   private final int minZ;
   private final List<Layers> all = new ArrayList<>(2);
   private final Biome[] uniform = new Biome[SIZE];
   private final boolean[] checked = new boolean[SIZE];
   @Nullable
   private Layers last;

   BiomeTints(ClientLevel level, int minX, int minY, int minZ) {
      this.level = level;
      this.minX = minX;
      this.minY = minY;
      this.minZ = minZ;
   }

   int get(BlockPos pos, ColorResolver resolver) {
      int x = pos.getX() - this.minX;
      int y = pos.getY() - this.minY;
      int z = pos.getZ() - this.minZ;
      if (x < 0 || y < 0 || z < 0 || x >= SIZE || y >= SIZE || z >= SIZE) {
         return this.level.getBlockTint(pos, resolver);
      }
      Layers layers = this.layersFor(resolver);
      int[] layer = layers.colours[y];
      if (layer == null) {
         if (++layers.asks[y] < LAYER_AFTER_ASKS) {
            return this.single(resolver, pos);
         }
         layer = blurRadius() == 0 ? this.sharpLayer(resolver, pos.getY()) : this.blurredLayer(resolver, pos.getY());
         layers.colours[y] = layer;
      }
      return layer[z * SIZE + x];
   }

   private static int blurRadius() {
      return Minecraft.getInstance().options.biomeBlendRadius().get();
   }

   private Layers layersFor(ColorResolver resolver) {
      if (this.last == null || this.last.resolver != resolver) {
         this.last = this.all.stream().filter(layers -> layers.resolver == resolver).findFirst().orElseGet(() -> {
            Layers added = new Layers(resolver);
            this.all.add(added);
            return added;
         });
      }
      return this.last;
   }

   /** The one biome that the blur can reach from this height, if there is only one. */
   @Nullable
   private Biome uniformBiome(int y) {
      int layer = y - this.minY;
      if (!this.checked[layer]) {
         this.checked[layer] = true;
         Biome[] biomes = ColumnBiomes.read(this.level, this.reach(y));
         boolean same = true;
         for (int i = 1; same && i < biomes.length; i++) {
            same = biomes[i] == biomes[0];
         }
         this.uniform[layer] = same ? biomes[0] : null;
      }
      return this.uniform[layer];
   }

   private ColumnBiomes.Square reach(int y) {
      int radius = blurRadius();
      return new ColumnBiomes.Square(this.minX - radius, y, this.minZ - radius, SIZE + 2 * radius);
   }

   private int single(ColorResolver resolver, BlockPos pos) {
      Biome same = this.uniformBiome(pos.getY());
      int radius = blurRadius();
      if (radius == 0) {
         return same != null ? resolver.getColor(same, pos.getX(), pos.getZ()) : this.level.getBlockTint(pos, resolver);
      }
      int size = 2 * radius + 1;
      ColumnBiomes.Square around = new ColumnBiomes.Square(pos.getX() - radius, pos.getY(), pos.getZ() - radius, size);
      Biome[] biomes = same != null ? null : ColumnBiomes.read(this.level, around);
      int red = 0;
      int green = 0;
      int blue = 0;
      for (int i = 0; i < size * size; i++) {
         int colour = resolver.getColor(same != null ? same : biomes[i], around.x() + i % size, around.z() + i / size);
         red += ARGB.red(colour);
         green += ARGB.green(colour);
         blue += ARGB.blue(colour);
      }
      int count = size * size;
      return ARGB.color(red / count, green / count, blue / count);
   }

   private int[] sharpLayer(ColorResolver resolver, int y) {
      int[] out = new int[SIZE * SIZE];
      MutableBlockPos at = new MutableBlockPos();
      for (int i = 0; i < out.length; i++) {
         at.set(this.minX + i % SIZE, y, this.minZ + i / SIZE);
         out[i] = resolver.getColor(this.level.getBiome(at).value(), at.getX(), at.getZ());
      }
      return out;
   }

   private int[] blurredLayer(ColorResolver resolver, int y) {
      ColumnBiomes.Square reach = this.reach(y);
      int size = reach.size();
      Biome same = this.uniformBiome(y);
      Biome[] biomes = same != null ? null : ColumnBiomes.read(this.level, reach);
      Sums sums = SUMS.get();
      sums.resize(size + 1);
      for (int z = 0; z < size; z++) {
         for (int x = 0; x < size; x++) {
            Biome biome = same != null ? same : biomes[z * size + x];
            sums.add(x, z, resolver.getColor(biome, reach.x() + x, reach.z() + z));
         }
      }
      int[] out = new int[SIZE * SIZE];
      for (int i = 0; i < out.length; i++) {
         out[i] = sums.average(i % SIZE, i / SIZE, size - SIZE + 1);
      }
      return out;
   }

   /** Running totals of the colours above and left of each point, so that any square's average takes four reads. */
   private static final class Sums {
      private int stride;
      private int[] red = new int[0];
      private int[] green = new int[0];
      private int[] blue = new int[0];

      void resize(int newStride) {
         if (this.stride != newStride) {
            this.stride = newStride;
            this.red = new int[newStride * newStride];
            this.green = new int[newStride * newStride];
            this.blue = new int[newStride * newStride];
         }
      }

      /** The first row and column are never written, so they stay 0. */
      void add(int x, int z, int colour) {
         int at = (z + 1) * this.stride + x + 1;
         this.add(this.red, at, ARGB.red(colour));
         this.add(this.green, at, ARGB.green(colour));
         this.add(this.blue, at, ARGB.blue(colour));
      }

      private void add(int[] sums, int at, int value) {
         sums[at] = value + sums[at - 1] + sums[at - this.stride] - sums[at - this.stride - 1];
      }

      int average(int x, int z, int width) {
         int from = z * this.stride + x;
         return ARGB.color(this.average(this.red, from, width), this.average(this.green, from, width), this.average(this.blue, from, width));
      }

      private int average(int[] sums, int from, int width) {
         int below = from + width * this.stride;
         return (sums[below + width] - sums[from + width] - sums[below] + sums[from]) / (width * width);
      }
   }

   private static final class Layers {
      private final ColorResolver resolver;
      private final int[][] colours = new int[SIZE][];
      private final int[] asks = new int[SIZE];

      Layers(ColorResolver resolver) {
         this.resolver = resolver;
      }
   }
}
