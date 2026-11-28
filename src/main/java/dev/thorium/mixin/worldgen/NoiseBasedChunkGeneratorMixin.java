package dev.thorium.mixin.worldgen;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.worldgen.RustTerrain;
import it.unimi.dsi.fastutil.shorts.ShortList;
import it.unimi.dsi.fastutil.shorts.ShortListIterator;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({NoiseBasedChunkGenerator.class})
public abstract class NoiseBasedChunkGeneratorMixin {
   private static final boolean CHECK = Boolean.getBoolean("thorium.worldgenCheck");
   private static final ThreadLocal<long[]> CHECK_START = new ThreadLocal<>();
   private static final ThreadLocal<byte[]> CHECK_CODES = new ThreadLocal<>();
   private static final ThreadLocal<Long> CHECK_GENERATOR = new ThreadLocal<>();
   private static final AtomicLong CHECKED = new AtomicLong();
   private static final AtomicLong MISMATCHED = new AtomicLong();
   private static final AtomicLong RUST_NANOS = new AtomicLong();
   private static final AtomicLong VANILLA_NANOS = new AtomicLong();
   @Shadow
   @Final
   private Holder<NoiseGeneratorSettings> settings;

   @Shadow
   private NoiseChunk createNoiseChunk(ChunkAccess chunk, StructureManager structureManager, Blender blender, RandomState randomState) {
      throw new AssertionError();
   }

   @Inject(
      method = {"doFill"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thorium$rustFill(
      Blender blender,
      StructureManager structureManager,
      RandomState randomState,
      ChunkAccess chunk,
      int cellMinY,
      int cellCountY,
      CallbackInfoReturnable<ChunkAccess> cir
   ) {
      if (ThoriumConfig.get().rustWorldgen || CHECK) {
         if (this.settings.is(NoiseGeneratorSettings.OVERWORLD)
            || this.settings.is(NoiseGeneratorSettings.LARGE_BIOMES)
            || this.settings.is(NoiseGeneratorSettings.AMPLIFIED)) {
            NoiseGeneratorSettings settings = (NoiseGeneratorSettings)this.settings.value();
            NoiseSettings noise = settings.noiseSettings();
            NoiseSettings clamped = noise.clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
            if (clamped.minY() == noise.minY() && clamped.height() == noise.height()) {
               NoiseChunk noiseChunk = chunk.getOrCreateNoiseChunk(c -> this.createNoiseChunk(c, structureManager, blender, randomState));
               if (!RustTerrain.needsVanilla(noiseChunk)) {
                  long generator = RustTerrain.generator(randomState, settings, structureManager.registryAccess());
                  if (generator != 0L) {
                     byte[] codes = new byte[256 * noise.height()];
                     long start = System.nanoTime();
                     if (RustTerrain.fill(generator, chunk.getPos().x(), chunk.getPos().z(), codes)) {
                        if (!CHECK && !RustTerrain.verifying(generator)) {
                           RustTerrain.write(chunk, codes, settings, noise.minY(), cellMinY, cellCountY, noise.getCellWidth(), noise.getCellHeight());
                           cir.setReturnValue(chunk);
                        } else {
                           RUST_NANOS.addAndGet(System.nanoTime() - start);
                           CHECK_CODES.set(codes);
                           CHECK_GENERATOR.set(generator);
                           CHECK_START.set(new long[]{System.nanoTime()});
                        }
                     }
                  }
               }
            }
         }
      }
   }

   @Inject(
      method = {"doFill"},
      at = {@At("RETURN")}
   )
   private void thorium$checkFill(
      Blender blender,
      StructureManager structureManager,
      RandomState randomState,
      ChunkAccess chunk,
      int cellMinY,
      int cellCountY,
      CallbackInfoReturnable<ChunkAccess> cir
   ) {
      byte[] codes = CHECK_CODES.get();
      if (codes != null) {
         CHECK_CODES.remove();
         long generator = CHECK_GENERATOR.get();
         VANILLA_NANOS.addAndGet(System.nanoTime() - CHECK_START.get()[0]);
         NoiseGeneratorSettings settings = (NoiseGeneratorSettings)this.settings.value();
         int minY = settings.noiseSettings().minY();
         int height = settings.noiseSettings().height();
         MutableBlockPos pos = new MutableBlockPos();
         int startX = chunk.getPos().getMinBlockX();
         int startZ = chunk.getPos().getMinBlockZ();
         int wrong = 0;
         String first = null;
         Set<Long> rustMarks = new HashSet<>();

         for (int y = minY; y < minY + height; y++) {
            for (int z = 0; z < 16; z++) {
               for (int x = 0; x < 16; x++) {
                  int code = codes[((y - minY) * 16 + z) * 16 + x];
                  BlockState expected = RustTerrain.state(code, settings);
                  if (expected == null) {
                     expected = Blocks.AIR.defaultBlockState();
                  }

                  BlockState actual = chunk.getBlockState(pos.set(startX + x, y, startZ + z));
                  if (actual != expected) {
                     wrong++;
                     if (first == null) {
                        first = startX + x + " " + y + " " + (startZ + z) + ": vanilla " + actual + ", rust " + expected;
                     }
                  }

                  if ((code & 128) != 0 && expected != Blocks.AIR.defaultBlockState() && !expected.getFluidState().isEmpty()) {
                     rustMarks.add(pos.asLong());
                  }
               }
            }
         }

         Set<Long> vanillaMarks = new HashSet<>();
         ShortList[] lists = chunk.getPostProcessing();

         for (int section = 0; section < lists.length; section++) {
            if (lists[section] != null) {
               ShortListIterator var31 = lists[section].iterator();

               while (var31.hasNext()) {
                  short packed = (Short)var31.next();
                  BlockPos p = ProtoChunk.unpackOffsetCoordinates(packed, chunk.getSectionYFromSectionIndex(section), chunk.getPos());
                  vanillaMarks.add(p.asLong());
               }
            }
         }

         boolean marksDiffer = !vanillaMarks.equals(rustMarks);
         RustTerrain.verified(generator, wrong == 0 && !marksDiffer, chunk.getPos() + ": " + (first != null ? first : "fluid marks"));
         if (CHECK) {
            long checked = CHECKED.incrementAndGet();
            if (wrong > 0 || marksDiffer) {
               long m = MISMATCHED.incrementAndGet();
               if (m <= 20L) {
                  Thorium.LOGGER
                     .warn(
                        "[wgcheck] chunk {} differs: {} blocks ({}), fluid marks {} vs {}",
                        new Object[]{chunk.getPos(), wrong, first, vanillaMarks.size(), rustMarks.size()}
                     );
               }
            }

            if (checked % 100L == 0L) {
               Thorium.LOGGER
                  .info(
                     "[wgcheck] {} chunks checked, {} differ; noise fill per chunk: rust {} ms, vanilla {} ms",
                     new Object[]{
                        checked,
                        MISMATCHED.get(),
                        String.format("%.2f", RUST_NANOS.get() / 1000000.0 / checked),
                        String.format("%.2f", VANILLA_NANOS.get() / 1000000.0 / checked)
                     }
                  );
            }
         }
      }
   }
}
