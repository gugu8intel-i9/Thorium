package dev.thorium.misc;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.thorium.Thorium;
import dev.thorium.gpu.MacCheck;
import dev.thorium.net.LatencyProbe;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.render.TerrainTuner;
import dev.thorium.world.ThoriumWorld;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

/** The /thorium command. */
public final class ThoriumCommands {
  private static final int BENCH_SECONDS = 20;
  private static final int MIN_BENCH_SECONDS = 5;
  private static final int MAX_BENCH_SECONDS = 300;
  private static final double PROFILE_SECONDS = 7.0;
  private static final String SECONDS = "seconds";

  private ThoriumCommands() {}

  /** Adds the "/thorium" command. */
  public static void register() {
    ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
        dispatcher.register(
            literal("thorium")
                .then(literal("stats").executes(context -> reply(context, TerrainStats.line())))
                .then(
                    literal("ping")
                        .executes(context -> reply(context, LatencyProbe.INSTANCE.summary())))
                .then(literal("profile").executes(ThoriumCommands::profile))
                .then(literal("tune").executes(ThoriumCommands::tune))
                .then(
                    literal("bench")
                        .executes(context -> bench(context, BENCH_SECONDS))
                        .then(
                            argument(
                                    SECONDS,
                                    IntegerArgumentType.integer(
                                        MIN_BENCH_SECONDS, MAX_BENCH_SECONDS))
                                .executes(context ->
                                    bench(
                                        context,
                                        IntegerArgumentType.getInteger(context, SECONDS)))))
                .then(literal("cost").executes(ThoriumCommands::cost))));
  }

  private static int reply(CommandContext<FabricClientCommandSource> context, String line) {
    context.getSource().sendFeedback(Component.literal(line));
    return Command.SINGLE_SUCCESS;
  }

  private static int profile(CommandContext<FabricClientCommandSource> context) {
    GpuProfiler.SECTIONS.timeFor(PROFILE_SECONDS);
    String macCheck = MacCheck.summary();
    if (!macCheck.isEmpty()) {
      reply(context, macCheck);
    }
    SectionProfiler.INSTANCE.start(lines -> report(context, lines));
    return reply(context, "Sampling where frame time goes for 5 seconds...");
  }

  private static void report(
      CommandContext<FabricClientCommandSource> context, List<String> sections) {
    Stream<String> head =
        Stream.of(
            "Thorium (" + renderer() + "): " + FrameReport.graphicsCard(),
            FrameReport.processor(),
            FrameReport.drawingCalls(),
            FrameReport.tips(),
            TerrainStats.line());
    Stream.concat(head.filter(line -> !line.isEmpty()), sections.stream())
        .forEach(line -> {
          reply(context, line);
          Thorium.LOGGER.info("[profile] {}", line);
        });
  }

  private static String renderer() {
    TerrainPipeline pipeline = ThoriumWorld.INSTANCE.pipeline().orElse(null);
    if (pipeline == null) {
      return "vanilla terrain";
    }
    return "tier "
        + pipeline.tier()
        + (pipeline.gpuCullingActive() ? "" : ", " + pipeline.variant().describe());
  }

  private static int tune(CommandContext<FabricClientCommandSource> context) {
    if (!TerrainTuner.INSTANCE.start(line -> reply(context, line))) {
      List<String> table = TerrainTuner.INSTANCE.lastTable();
      if (table.isEmpty()) {
        reply(context, "Thorium: can't tune right now.");
      }
      table.forEach(line -> reply(context, line));
    }
    return Command.SINGLE_SUCCESS;
  }

  private static int bench(CommandContext<FabricClientCommandSource> context, int seconds) {
    Benchmark.start(seconds, line -> reply(context, line));
    return Command.SINGLE_SUCCESS;
  }

  private static int cost(CommandContext<FabricClientCommandSource> context) {
    if (TerrainTuner.INSTANCE.running()
        || !PartCosts.INSTANCE.start(line -> reply(context, line))) {
      reply(context, "Thorium: another test is running; try again in a minute.");
    }
    return Command.SINGLE_SUCCESS;
  }
}
