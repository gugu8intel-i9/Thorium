package dev.thorium.misc;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.thorium.Thorium;
import dev.thorium.gpu.MacCheck;
import dev.thorium.net.LatencyProbe;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.render.TerrainTuner;
import dev.thorium.world.ThoriumWorld;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class ThoriumCommands {
   private ThoriumCommands() {
   }

   public static void register() {
      ClientCommandRegistrationCallback.EVENT
         .register(
            (ClientCommandRegistrationCallback)(dispatcher, registryAccess) -> dispatcher.register(
               (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)ClientCommands.literal(
                                 "thorium"
                              )
                              .then(ClientCommands.literal("stats").executes(context -> {
                                 ((FabricClientCommandSource)context.getSource())
                                    .sendFeedback(Component.literal(Benchmark.statsLine(Minecraft.getInstance().getFps())));
                                 return 1;
                              })))
                           .then(ClientCommands.literal("ping").executes(context -> {
                              ((FabricClientCommandSource)context.getSource()).sendFeedback(Component.literal(LatencyProbe.INSTANCE.summary()));
                              return 1;
                           })))
                        .then(
                           ClientCommands.literal("profile")
                              .executes(
                                 context -> {
                                    GpuProfiler.timeFor(7.0);
                                    String macCheck = MacCheck.summary();
                                    if (!macCheck.isEmpty()) {
                                       ((FabricClientCommandSource)context.getSource()).sendFeedback(Component.literal(macCheck));
                                    }

                                    ((FabricClientCommandSource)context.getSource())
                                       .sendFeedback(Component.literal("Sampling where frame time goes for 5 seconds..."));
                                    FabricClientCommandSource source = (FabricClientCommandSource)context.getSource();
                                    SectionProfiler.INSTANCE
                                       .start(
                                          lines -> {
                                             TerrainPipeline pipeline = ThoriumWorld.INSTANCE.pipeline();
                                             String tier = pipeline == null
                                                ? "vanilla terrain"
                                                : "tier " + pipeline.tier() + (pipeline.gpuCullingActive() ? "" : ", " + pipeline.variant().describe());
                                             List<String> head = new ArrayList<>();
                                             head.add("Thorium (" + tier + "): " + GpuProfiler.summary());
                                             String rest = GpuProfiler.restSummary();
                                             if (!rest.isEmpty()) {
                                                head.add(rest);
                                             }

                                             head.add(FrameProfiler.summary());
                                             head.add(GpuProfiler.callSummary());
                                             String tips = FrameProfiler.tips();
                                             if (!tips.isEmpty()) {
                                                head.add(tips);
                                             }

                                             head.add(Benchmark.statsLine(Minecraft.getInstance().getFps()));

                                             for (String line : head) {
                                                source.sendFeedback(Component.literal(line));
                                                Thorium.LOGGER.info("[profile] {}", line);
                                             }

                                             for (String line : lines) {
                                                source.sendFeedback(Component.literal(line));
                                                Thorium.LOGGER.info("[profile] {}", line);
                                             }
                                          }
                                       );
                                    return 1;
                                 }
                              )
                        ))
                     .then(ClientCommands.literal("tune").executes(context -> {
                        FabricClientCommandSource source = (FabricClientCommandSource)context.getSource();
                        if (!TerrainTuner.INSTANCE.start(line -> source.sendFeedback(Component.literal(line)))) {
                           String table = TerrainTuner.INSTANCE.lastTable();
                           source.sendFeedback(Component.literal(table.isEmpty() ? "Thorium: can't tune right now." : table));
                        }

                        return 1;
                     })))
                  .then(((LiteralArgumentBuilder)ClientCommands.literal("bench").executes(context -> {
                     Benchmark.start(20, line -> ((FabricClientCommandSource)context.getSource()).sendFeedback(Component.literal(line)));
                     return 1;
                  })).then(ClientCommands.argument("seconds", IntegerArgumentType.integer(5, 300)).executes(context -> {
                     int seconds = IntegerArgumentType.getInteger(context, "seconds");
                     Benchmark.start(seconds, line -> ((FabricClientCommandSource)context.getSource()).sendFeedback(Component.literal(line)));
                     return 1;
                  }))))
                  .then(ClientCommands.literal("cost").executes(context -> {
                     FabricClientCommandSource source = (FabricClientCommandSource)context.getSource();
                     if (TerrainTuner.INSTANCE.running() || !PartCosts.INSTANCE.start(line -> source.sendFeedback(Component.literal(line)))) {
                        source.sendFeedback(Component.literal("Thorium: another test is running; try again in a minute."));
                     }

                     return 1;
                  }))
            )
         );
   }
}
