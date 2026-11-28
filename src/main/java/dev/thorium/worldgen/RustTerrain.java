package dev.thorium.worldgen;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.thorium.Thorium;
import dev.thorium.mixin.worldgen.BeardifierAccessor;
import dev.thorium.mixin.worldgen.BlendedNoiseAccessor;
import dev.thorium.mixin.worldgen.ImprovedNoiseAccessor;
import dev.thorium.mixin.worldgen.NoiseChunkAccessor;
import dev.thorium.mixin.worldgen.NormalNoiseAccessor;
import dev.thorium.mixin.worldgen.PerlinNoiseAccessor;
import dev.thorium.mixin.worldgen.XoroshiroFactoryAccessor;
import dev.thorium.nativebridge.NativeCore;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.foreign.Linker.Option;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Holder.Reference;
import net.minecraft.core.HolderLookup.RegistryLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource.XoroshiroPositionalRandomFactory;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters;
import org.jspecify.annotations.Nullable;

public final class RustTerrain {
   private static final long FAILED = -1L;
   private static final Map<RandomState, Long> GENERATORS = Collections.synchronizedMap(new WeakHashMap<>());
   @Nullable
   private static MethodHandle create;
   @Nullable
   private static MethodHandle fill;
   private static boolean linked;
   private static final int VERIFY_CHUNKS = 32;
   private static final Map<Long, AtomicInteger> VERIFIED = new ConcurrentHashMap<>();

   private RustTerrain() {
   }

   private static synchronized boolean link() {
      if (linked) {
         return create != null;
      } else {
         linked = true;
         NativeCore core = NativeCore.get();
         if (core == null) {
            return false;
         } else {
            try {
               Linker linker = Linker.nativeLinker();
               create = linker.downcallHandle(
                  core.lookup().find("thorium_wg_create").orElseThrow(),
                  FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_INT)
               );
               fill = linker.downcallHandle(
                  core.lookup().find("thorium_wg_fill").orElseThrow(),
                  FunctionDescriptor.of(
                     ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG
                  ),
                  Option.critical(true)
               );
               return true;
            } catch (Throwable var2) {
               Thorium.LOGGER.warn("Thorium Rust world generation unavailable", var2);
               create = null;
               return false;
            }
         }
      }
   }

   public static boolean needsVanilla(NoiseChunk noiseChunk) {
      NoiseChunkAccessor chunk = (NoiseChunkAccessor)noiseChunk;
      if (!chunk.thorium$blender().isEmpty()) {
         return true;
      } else if (!(chunk.thorium$beardifier() instanceof Beardifier beardifier)) {
         return false;
      } else {
         BeardifierAccessor b = (BeardifierAccessor)beardifier;
         return !b.thorium$pieces().isEmpty() || !b.thorium$junctions().isEmpty();
      }
   }

   public static long generator(RandomState randomState, NoiseGeneratorSettings settings, RegistryAccess registries) {
      Long handle = GENERATORS.get(randomState);
      if (handle != null) {
         return handle == -1L ? 0L : handle;
      } else {
         synchronized (GENERATORS) {
            handle = GENERATORS.get(randomState);
            if (handle == null) {
               handle = build(randomState, settings, registries);
               GENERATORS.put(randomState, handle);
            }
         }

         return handle == -1L ? 0L : handle;
      }
   }

   private static long build(RandomState randomState, NoiseGeneratorSettings settings, RegistryAccess registries) {
      if (!link()) {
         return -1L;
      } else {
         String why = unsupported(randomState, settings);
         if (why != null) {
            Thorium.LOGGER.info("Thorium terrain generation in Rust: not for these world settings ({}); vanilla generates", why);
            return -1L;
         } else {
            long start = System.nanoTime();

            try {
               String json = describe(randomState, settings, registries);
               String dump = System.getProperty("thorium.worldgenDump");
               if (dump != null) {
                  Files.writeString(Path.of(dump), json);
               }

               long var14;
               try (Arena arena = Arena.ofConfined()) {
                  byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                  MemorySegment text = arena.allocate(bytes.length);
                  MemorySegment.copy(bytes, 0, text, ValueLayout.JAVA_BYTE, 0L, bytes.length);
                  MemorySegment error = arena.allocate(1024L);
                  long handle = (long)create.invokeExact((MemorySegment)text, (long)bytes.length, (MemorySegment)error, (int)1024);
                  if (handle == 0L) {
                     Thorium.LOGGER.warn("Thorium terrain generation in Rust: {}; vanilla generates", error.getString(0L));
                     return -1L;
                  }

                  Thorium.LOGGER
                     .info(
                        "Thorium terrain generation in Rust ready ({} KB of terrain data, {} ms)", bytes.length / 1024, (System.nanoTime() - start) / 1000000L
                     );
                  var14 = handle;
               }

               return var14;
            } catch (Throwable var18) {
               Thorium.LOGGER.warn("Thorium terrain generation in Rust failed to start; vanilla generates", var18);
               return -1L;
            }
         }
      }
   }

   @Nullable
   private static String unsupported(RandomState randomState, NoiseGeneratorSettings settings) {
      if (settings.useLegacyRandomSource()) {
         return "legacy random source";
      } else if (randomState.aquiferRandom() instanceof XoroshiroPositionalRandomFactory && randomState.oreRandom() instanceof XoroshiroPositionalRandomFactory
         )
       {
         BlockState fluid = settings.defaultFluid();
         if (fluid != Blocks.WATER.defaultBlockState() && fluid != Blocks.LAVA.defaultBlockState() && fluid != Blocks.AIR.defaultBlockState()) {
            return "default fluid " + fluid;
         } else {
            return settings.noiseSettings().getCellWidth() != 4 ? "cell width" : null;
         }
      } else {
         return "random source";
      }
   }

   private static String describe(RandomState randomState, NoiseGeneratorSettings settings, RegistryAccess registries) {
      RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registries);
      StringBuilder out = new StringBuilder(1048576);
      out.append("{\"router\":").append(NoiseRouter.CODEC.encodeStart(ops, settings.noiseRouter()).getOrThrow());
      out.append(",\"functions\":{");
      boolean first = true;
      RegistryLookup<DensityFunction> functions = registries.lookupOrThrow(Registries.DENSITY_FUNCTION);

      for (Reference<DensityFunction> holder : (Iterable<Reference<DensityFunction>>)functions.listElements()::iterator) {
         JsonElement json = (JsonElement)DensityFunctions.DIRECT_CODEC.encodeStart(ops, (DensityFunction)holder.value()).getOrThrow();
         out.append(first ? "" : ",").append('"').append(holder.key().identifier()).append("\":").append(json);
         first = false;
      }

      out.append("},\"noises\":{");
      first = true;

      for (Reference<NoiseParameters> holder : (Iterable<Reference<NoiseParameters>>)registries.lookupOrThrow(Registries.NOISE).listElements()::iterator) {
         NormalNoise noise = randomState.getOrCreateNoise(holder.key());
         NormalNoiseAccessor n = (NormalNoiseAccessor)noise;
         out.append(first ? "" : ",")
            .append('"')
            .append(holder.key().identifier())
            .append("\":{\"value_factor\":")
            .append(n.thorium$valueFactor())
            .append(",\"max\":")
            .append(noise.maxValue())
            .append(",\"first\":");
         perlin(out, n.thorium$first());
         out.append(",\"second\":");
         perlin(out, n.thorium$second());
         out.append('}');
         first = false;
      }

      out.append('}');
      BlendedNoise[] blended = new BlendedNoise[1];
      randomState.router().finalDensity().mapAll(f -> {
         if (f instanceof BlendedNoise b) {
            blended[0] = b;
         }

         return f;
      });
      if (blended[0] != null) {
         BlendedNoiseAccessor b = (BlendedNoiseAccessor)blended[0];
         out.append(",\"blended\":{\"min\":");
         perlin(out, b.thorium$min());
         out.append(",\"max\":");
         perlin(out, b.thorium$max());
         out.append(",\"main\":");
         perlin(out, b.thorium$main());
         out.append(",\"xzm\":")
            .append(b.thorium$xzMultiplier())
            .append(",\"ym\":")
            .append(b.thorium$yMultiplier())
            .append(",\"xzf\":")
            .append(b.thorium$xzFactor())
            .append(",\"yf\":")
            .append(b.thorium$yFactor())
            .append(",\"smear\":")
            .append(b.thorium$smear())
            .append(",\"maxv\":")
            .append(blended[0].maxValue())
            .append('}');
      }

      NoiseSettings noise = settings.noiseSettings();
      XoroshiroFactoryAccessor aquifer = (XoroshiroFactoryAccessor)randomState.aquiferRandom();
      XoroshiroFactoryAccessor ore = (XoroshiroFactoryAccessor)randomState.oreRandom();
      BlockState fluid = settings.defaultFluid();
      out.append(",\"settings\":{\"min_y\":")
         .append(noise.minY())
         .append(",\"height\":")
         .append(noise.height())
         .append(",\"cell_w\":")
         .append(noise.getCellWidth())
         .append(",\"cell_h\":")
         .append(noise.getCellHeight())
         .append(",\"sea_level\":")
         .append(settings.seaLevel())
         .append(",\"aquifers\":")
         .append(settings.isAquifersEnabled())
         .append(",\"ore_veins\":")
         .append(settings.oreVeinsEnabled())
         .append(",\"fluid\":\"")
         .append(fluid == Blocks.LAVA.defaultBlockState() ? "lava" : (fluid.isAir() ? "air" : "water"))
         .append('"')
         .append(",\"aquifer_seed\":[")
         .append(aquifer.thorium$lo())
         .append(',')
         .append(aquifer.thorium$hi())
         .append(']')
         .append(",\"ore_seed\":[")
         .append(ore.thorium$lo())
         .append(',')
         .append(ore.thorium$hi())
         .append("]}}");
      return out.toString();
   }

   private static void perlin(StringBuilder out, PerlinNoise noise) {
      PerlinNoiseAccessor p = (PerlinNoiseAccessor)noise;
      out.append("{\"input\":").append(p.thorium$inputFactor()).append(",\"value\":").append(p.thorium$valueFactor()).append(",\"amps\":[");
      DoubleList amplitudes = p.thorium$amplitudes();

      for (int i = 0; i < amplitudes.size(); i++) {
         out.append(i == 0 ? "" : ",").append(amplitudes.getDouble(i));
      }

      out.append("],\"levels\":[");
      ImprovedNoise[] levels = p.thorium$levels();

      for (int i = 0; i < levels.length; i++) {
         out.append(i == 0 ? "" : ",");
         ImprovedNoise level = levels[i];
         if (level == null) {
            out.append("null");
         } else {
            out.append("{\"x\":").append(level.xo).append(",\"y\":").append(level.yo).append(",\"z\":").append(level.zo).append(",\"p\":[");
            byte[] perm = ((ImprovedNoiseAccessor)(Object)level).thorium$p();

            for (int j = 0; j < perm.length; j++) {
               out.append(j == 0 ? "" : ",").append(perm[j] & 255);
            }

            out.append("]}");
         }
      }

      out.append("]}");
   }

   public static boolean verifying(long generator) {
      return VERIFIED.computeIfAbsent(generator, g -> new AtomicInteger()).get() < 32;
   }

   public static void verified(long generator, boolean same, String where) {
      if (!same) {
         synchronized (GENERATORS) {
            GENERATORS.replaceAll((state, handle) -> handle == generator ? -1L : handle);
         }

         Thorium.LOGGER.warn("Thorium terrain generation in Rust differs from vanilla at {}; vanilla generates this world", where);
      } else {
         if (VERIFIED.get(generator).incrementAndGet() == 32) {
            Thorium.LOGGER.info("Thorium terrain generation in Rust matches vanilla on {} chunks; Rust generates from now on", 32);
         }
      }
   }

   public static boolean fill(long generator, int chunkX, int chunkZ, byte[] out) {
      try {
         return (int)fill.invokeExact((long)generator, (int)chunkX, (int)chunkZ, (MemorySegment)MemorySegment.ofArray(out), (long)out.length) == 0;
      } catch (Throwable var6) {
         return false;
      }
   }

   @Nullable
   public static BlockState state(int code, NoiseGeneratorSettings settings) {
      return switch (code & 127) {
         case 0 -> null;
         case 1 -> settings.defaultBlock();
         case 2 -> settings.defaultFluid();
         case 3 -> Blocks.LAVA.defaultBlockState();
         case 4 -> Blocks.COPPER_ORE.defaultBlockState();
         case 5 -> Blocks.RAW_COPPER_BLOCK.defaultBlockState();
         case 6 -> Blocks.GRANITE.defaultBlockState();
         case 7 -> Blocks.DEEPSLATE_IRON_ORE.defaultBlockState();
         case 8 -> Blocks.RAW_IRON_BLOCK.defaultBlockState();
         case 9 -> Blocks.TUFF.defaultBlockState();
         default -> settings.defaultBlock();
      };
   }

   public static void write(
      ChunkAccess chunk, byte[] codes, NoiseGeneratorSettings settings, int minY, int cellMinY, int cellCountY, int cellWidth, int cellHeight
   ) {
      Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Types.OCEAN_FLOOR_WG);
      Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Types.WORLD_SURFACE_WG);
      int startX = chunk.getPos().getMinBlockX();
      int startZ = chunk.getPos().getMinBlockZ();
      MutableBlockPos pos = new MutableBlockPos();
      int cells = 16 / cellWidth;

      for (int cellX = 0; cellX < cells; cellX++) {
         for (int cellZ = 0; cellZ < cells; cellZ++) {
            int lastSectionIndex = chunk.getSectionsCount() - 1;
            LevelChunkSection section = chunk.getSection(lastSectionIndex);

            for (int cellY = cellCountY - 1; cellY >= 0; cellY--) {
               for (int inY = cellHeight - 1; inY >= 0; inY--) {
                  int y = (cellMinY + cellY) * cellHeight + inY;
                  int sectionIndex = chunk.getSectionIndex(y);
                  if (lastSectionIndex != sectionIndex) {
                     lastSectionIndex = sectionIndex;
                     section = chunk.getSection(sectionIndex);
                  }

                  for (int inX = 0; inX < cellWidth; inX++) {
                     int x = cellX * cellWidth + inX;

                     for (int inZ = 0; inZ < cellWidth; inZ++) {
                        int z = cellZ * cellWidth + inZ;
                        int code = codes[((y - minY) * 16 + z) * 16 + x];
                        BlockState state = state(code, settings);
                        if (state != null && state != Blocks.AIR.defaultBlockState()) {
                           section.setBlockState(x, y & 15, z, state, false);
                           oceanFloor.update(x, y, z, state);
                           worldSurface.update(x, y, z, state);
                           if ((code & 128) != 0 && !state.getFluidState().isEmpty()) {
                              pos.set(startX + x, y, startZ + z);
                              chunk.markPosForPostProcessing(pos);
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }
}
