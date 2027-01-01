package dev.thorium.misc;

import dev.thorium.Thorium;
import dev.thorium.cache.AssetCaches;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.cull.Culling;
import dev.thorium.entity.FastCubes;
import dev.thorium.net.LatencyProbe;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.render.TerrainStorage;
import dev.thorium.world.SectionManager;
import dev.thorium.world.ThoriumWorld;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import org.jspecify.annotations.Nullable;

public final class Benchmark {
   private static final boolean LOG_STATS = Boolean.getBoolean("thorium.logStats");
   private static final long LOG_INTERVAL_NANOS = 5000000000L;
   private static final int AUTO_BENCH_SECONDS = Integer.getInteger("thorium.autoBench", 0);
   private static final long AUTO_BENCH_DELAY_NANOS = 60000000000L;
   private static final String FIXED_YAW = System.getProperty("thorium.cameraYaw");
   private static final String FIXED_PITCH = System.getProperty("thorium.cameraPitch");
   private static final String FIXED_POS = System.getProperty("thorium.cameraPos");
   private static int teleports;
   private static final int TOGGLE_SECONDS = Integer.getInteger("thorium.toggleSeconds", 0);
   private static long firstFrame;
   private static boolean autoBenchStarted;
   private static long lastFrame;
   private static long lastLog;
   private static int framesSinceLog;
   @Nullable
   private static long[] samples;
   private static int sampleCount;
   private static long benchStart;
   private static long benchDuration;
   private static float startYaw;
   private static final float TURNS = Float.parseFloat(System.getProperty("thorium.benchTurns", "1"));
   @Nullable
   private static Consumer<String> output;

   private Benchmark() {
   }

   public static void start(int seconds, Consumer<String> reporter) {
      LocalPlayer player = Minecraft.getInstance().player;
      if (player != null) {
         samples = new long[seconds * 2000];
         sampleCount = 0;
         benchStart = System.nanoTime();
         benchDuration = seconds * 1000000000L;
         startYaw = player.getYRot();
         output = reporter;
         reporter.accept("Thorium benchmark running for " + seconds + " s...");
      }
   }

   public static boolean isRunning() {
      return samples != null;
   }

   public static void onFrame() {
      long now = System.nanoTime();
      long frame = lastFrame == 0L ? 0L : now - lastFrame;
      lastFrame = now;
      framesSinceLog++;
      if (firstFrame == 0L) {
         firstFrame = now;
      }

      if (AUTO_BENCH_SECONDS > 0 && !autoBenchStarted && now - firstFrame > 60000000000L) {
         autoBenchStarted = true;
         start(AUTO_BENCH_SECONDS, line -> {});
         SectionProfiler.INSTANCE.start(lines -> lines.forEach(l -> Thorium.LOGGER.info("[profile] {}", l)));
      }

      if (TOGGLE_SECONDS > 0 && firstFrame != 0L) {
         long phase = (now - firstFrame) / (TOGGLE_SECONDS * 1000000000L);
         boolean on = phase % 2L == 1L;
         if (ThoriumConfig.get().entityFaceCulling != on) {
            ThoriumConfig.get().entityFaceCulling = on;
            if (Boolean.getBoolean("thorium.toggleAll")) {
               ThoriumConfig.get().entityOcclusion = on;
               ThoriumConfig.get().entityLodPixels = on ? 2 : 0;
            }

            Thorium.LOGGER.info("[toggle] entityFaceCulling={} phase {}", on, phase);
         }
      }

      if (FIXED_POS != null && teleports < 2 && now - firstFrame > teleports * 15000000000L) {
         teleports++;
         teleportForTest(FIXED_POS);
      }

      if (FIXED_YAW != null && samples == null) {
         LocalPlayer player = Minecraft.getInstance().player;
         if (player != null) {
            float yaw = Float.parseFloat(FIXED_YAW);
            float pitch = FIXED_PITCH == null ? 0.0F : Float.parseFloat(FIXED_PITCH);
            player.setYRot(yaw);
            player.yRotO = yaw;
            player.setXRot(pitch);
            player.xRotO = pitch;
         }
      }

      if (samples != null && frame > 0L) {
         if (sampleCount < samples.length) {
            samples[sampleCount++] = frame;
         }

         long elapsed = now - benchStart;
         LocalPlayer player = Minecraft.getInstance().player;
         if (player != null) {
            float yaw = startYaw + 360.0F * TURNS * (float)elapsed / (float)benchDuration;
            player.setYRot(yaw);
            player.yRotO = yaw;
         }

         if (elapsed >= benchDuration) {
            finish();
         }
      }

      if (LOG_STATS && now - lastLog > 5000000000L) {
         double fps = framesSinceLog * 1.0E9 / (now - lastLog);
         if (lastLog != 0L) {
            Thorium.LOGGER.info("[stats] {}", statsLine(fps));
            Thorium.LOGGER.info("[stats] profile: {}", GpuProfiler.summary());
            Thorium.LOGGER.info("[stats] calls: {}", GpuProfiler.callSummary());
            Thorium.LOGGER.info("[stats] gpu parts: {}", GpuProfiler.restSummary());
            Thorium.LOGGER.info("[stats] cpu: {}", FrameProfiler.summary());
            Thorium.LOGGER.info("[stats] caches: {}", AssetCaches.summary());
            if (FastCubes.statPrepares > 0L) {
               Thorium.LOGGER
                  .info(
                     "[stats] entity faces: {} tested, {}% skipped; feature prepare {} us/frame",
                     new Object[]{
                        FastCubes.statFaces,
                        FastCubes.statFaces == 0L ? 0L : 100L * FastCubes.statSkipped / FastCubes.statFaces,
                        FastCubes.statPrepareNanos / 1000L / FastCubes.statPrepares
                     }
                  );
               FastCubes.statSkipped = 0L;
               FastCubes.statFaces = 0L;
               FastCubes.statPrepares = 0L;
               FastCubes.statPrepareNanos = 0L;
            }

            if (LatencyProbe.INSTANCE.hasData()) {
               Thorium.LOGGER.info("[stats] ping: {}", LatencyProbe.INSTANCE.summary());
            }

            SectionManager manager = ThoriumWorld.INSTANCE.manager();
            if (manager != null && manager.stats().built() > 0) {
               AtomicLongArray stages = manager.mesher().stageNanos;
               long n = manager.stats().built();
               Thorium.LOGGER
                  .info(
                     "[stats] mesh stages us/section: expand {} classify {} visgraph {} gather {} kernel {}",
                     new Object[]{
                        stages.get(0) / 1000L / n, stages.get(1) / 1000L / n, stages.get(2) / 1000L / n, stages.get(3) / 1000L / n, stages.get(4) / 1000L / n
                     }
                  );
            }
         }

         lastLog = now;
         framesSinceLog = 0;
      }
   }

   private static void teleportForTest(String spec) {
      Minecraft minecraft = Minecraft.getInstance();
      MinecraftServer server = minecraft.getSingleplayerServer();
      if (server != null && minecraft.player != null) {
         String[] parts = spec.split(",");
         int x = Integer.parseInt(parts[0].trim());
         int z = Integer.parseInt(parts[1].trim());
         UUID id = minecraft.player.getUUID();
         server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
               player.level().getChunk(x >> 4, z >> 4);
               player.getAbilities().invulnerable = true;
               player.getAbilities().mayfly = true;
               player.getAbilities().flying = true;
               player.onUpdateAbilities();
               int y = parts.length > 2 ? Integer.parseInt(parts[2].trim()) : 2 + player.level().getHeight(Types.MOTION_BLOCKING, x, z);
               player.connection.teleport(x + 0.5, y, z + 0.5, player.getYRot(), player.getXRot());
               if (teleports == 2) {
                  spawnTestEntities(player, x, y, z);
               }
            }
         });
      }
   }

   private static void spawnTestEntities(ServerPlayer player, int x, int y, int z) {
      int count = Integer.getInteger("thorium.spawnEntities", 0);
      EntityType<?>[] types = {
         EntityTypes.COW,
         EntityTypes.HUSK,
         EntityTypes.SHEEP,
         EntityTypes.VILLAGER,
         EntityTypes.PIG,
         EntityTypes.WITHER_SKELETON,
         EntityTypes.WOLF,
         EntityTypes.ARMOR_STAND
      };
      ServerLevel level = player.level();
      int side = (int)Math.ceil(Math.sqrt(count));

      for (int i = 0; i < count; i++) {
         Entity e = types[i % types.length].create(level, EntitySpawnReason.COMMAND);
         if (e != null) {
            double ex = x - side + 2.0 * (i % side) + 0.5;
            double ez = z - side + 2.0 * (i / side) + 0.5;
            e.setPos(ex, y - 1, ez);
            e.setNoGravity(true);
            e.setPermanentlyInvulnerable(true);
            e.setSilent(true);
            if (e instanceof Mob mob) {
               mob.setNoAi(true);
               mob.setPersistenceRequired();
            }

            level.addFreshEntity(e);
         }
      }
   }

   private static long evictedRamMB(TerrainStorage storage) {
      return Math.max(0L, storage.ramBytes() - storage.usedBytes()) / 1048576L;
   }

   private static void finish() {
      long[] data = Arrays.copyOf(samples, sampleCount);
      samples = null;
      Consumer<String> reporter = output;
      output = null;
      if (data.length != 0 && reporter != null) {
         Arrays.sort(data);
         double total = 0.0;

         for (long d : data) {
            total += d;
         }

         double avgFps = data.length * 1.0E9 / total;
         int lowCount = Math.max(1, data.length / 100);
         double lowTotal = 0.0;

         for (int i = data.length - lowCount; i < data.length; i++) {
            lowTotal += data[i];
         }

         double lowFps = lowCount * 1.0E9 / lowTotal;
         String result = String.format(Locale.ROOT, "Thorium benchmark: %d frames, average %.1f FPS, 1%% low %.1f FPS", data.length, avgFps, lowFps);
         Thorium.LOGGER.info(result);
         reporter.accept(result);
      }
   }

   public static String statsLine(double fps) {
      ThoriumWorld world = ThoriumWorld.INSTANCE;
      TerrainPipeline pipeline = world.pipeline();
      SectionManager manager = world.manager();
      long built = manager == null ? 0 : manager.stats().built();
      double meshMicros = built == 0 ? 0.0 : manager.stats().nanos() / 1000.0 / built;
      double quadsPerSection = built == 0 ? 0.0 : (double)manager.stats().quads() / built;
      return String.format(
         Locale.ROOT,
         "%.1f fps | visible sections %d (%d not built yet), draws %d (%d before merging%s), quads %dk %s, face groups skipped %d, water gaps %d | builds pending %d, built %d (%d early), %.0f us/section, %.0f quads/section, greedy %d->%d faces | VRAM %d/%d MB, %d sections moved to RAM (%d MB), %d evictions, %d restores, RAM cache %d MB (%d reused, %d built) | culled entities %d, block entities %d, particles %d",
         fps,
         world.visibleSections().size(),
         world.visibleSections().stream().filter(sec -> !sec.built).count(),
         pipeline == null ? 0 : pipeline.statDraws,
         pipeline == null ? 0 : pipeline.statDrawsBeforeMerge,
         pipeline != null && !pipeline.gpuCullingActive() && pipeline.variant().flatFor(pipeline.tier()) ? ", flat" : "",
         pipeline == null ? 0L : pipeline.statQuads / 1000L,
         pipeline == null ? "" : java.util.Arrays.toString(java.util.Arrays.stream(pipeline.statKindQuads).map(q -> q / 1000L).toArray()),
         pipeline == null ? 0 : pipeline.statGroupsSkipped,
         pipeline == null ? 0L : pipeline.statTranslucentMissing,
         manager == null ? 0 : manager.pendingBuilds(),
         built,
         manager == null ? 0 : manager.stats().builtEarly(),
         meshMicros,
         quadsPerSection,
         manager == null ? 0L : manager.stats().mergeInput(),
         manager == null ? 0L : manager.stats().mergeOutput(),
         world.storage() == null ? 0L : world.storage().usedBytes() / 1048576L,
         world.storage() == null ? 0L : world.storage().budgetBytes() / 1048576L,
         world.storage() == null ? 0 : world.storage().evictedCount(),
         world.storage() == null ? 0L : evictedRamMB(world.storage()),
         world.storage() == null ? 0L : world.storage().evictedTotal,
         world.storage() == null ? 0L : world.storage().restoredTotal,
         manager == null ? 0L : manager.meshCache().usedBytes() / 1048576L,
         manager == null ? 0L : manager.meshCache().hits,
         manager == null ? 0L : manager.meshCache().misses,
         Culling.statEntitiesCulled,
         Culling.statBlockEntitiesCulled,
         Culling.statParticlesCulled
      );
   }
}
