package dev.thorium.mixin.net;

import dev.thorium.Thorium;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.net.ChunkPacer;
import dev.thorium.net.LatencyProbe;
import dev.thorium.net.LinkMeter;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ClientPacketListener.class})
abstract class ClientPacketListenerMixin {
  @Unique private boolean thoriumLogged;
  @Unique private long thoriumLastWindow;

  @Shadow
  public abstract Connection getConnection();

  @Inject(
      method = {"tick"},
      at = {@At("HEAD")})
  void thoriumProbe(CallbackInfo unusedCi) {
    Connection connection = this.getConnection();
    if (connection.isMemoryConnection()) {
      ChunkPacer.INSTANCE.setEnabled(false);
    } else {
      boolean enabled = ThoriumConfig.get().latencyControl;
      ChunkPacer.INSTANCE.setEnabled(enabled);
      ChunkPacer.INSTANCE.setTargetMs(ThoriumConfig.get().pingTargetMs);
      if (!this.thoriumLogged) {
        this.thoriumLogged = true;
        LatencyProbe.INSTANCE.reset();
        String state = enabled ? "on" : "off";
        Thorium.LOGGER.info("Thorium ping control {} for this server", state);
      }

      long now = Util.getMillis();
      if (LatencyProbe.INSTANCE.shouldSend(now)) {
        connection.send(new ServerboundPingRequestPacket(now));
      }

      if (now - this.thoriumLastWindow >= ChunkPacer.WINDOW_MS) {
        this.thoriumLastWindow = now;
        ChunkPacer.INSTANCE.onWindow(
            new ChunkPacer.Totals(now, LinkMeter.BYTES.get(), LinkMeter.CHUNKS.get()),
            LatencyProbe.INSTANCE.recentQueueDelay());
      }
    }
  }

  @Inject(
      method = {"handleSetTime"},
      at = {@At("HEAD")})
  void thoriumServerTime(ClientboundSetTimePacket packet, CallbackInfo unusedCi) {
    ChunkPacer.INSTANCE.onServerTime(packet.gameTime(), Util.getMillis());
  }

  @Inject(
      method = {"handleChunkBatchFinished"},
      at = {@At("HEAD")})
  void thoriumCountChunks(ClientboundChunkBatchFinishedPacket packet, CallbackInfo unusedCi) {
    LinkMeter.CHUNKS.addAndGet(packet.batchSize());
  }

  @Inject(
      method = {"handlePongResponse"},
      at = {@At("HEAD")})
  void thoriumPong(ClientboundPongResponsePacket packet, CallbackInfo unusedCi) {
    long now = Util.getMillis();
    LatencyProbe.INSTANCE.onSample(now, now - packet.time());
  }
}
