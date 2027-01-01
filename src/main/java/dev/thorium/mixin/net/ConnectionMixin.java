package dev.thorium.mixin.net;

import dev.thorium.net.LinkMeter;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Connection.class})
public abstract class ConnectionMixin {
  @Shadow
  public abstract boolean isMemoryConnection();

  @Shadow
  public abstract PacketFlow getSending();

  @Inject(
      method = {"channelActive"},
      at = {@At("TAIL")})
  private void thoriumMeter(ChannelHandlerContext ctx, CallbackInfo unusedCi) {
    if (this.getSending() == PacketFlow.SERVERBOUND
        && !this.isMemoryConnection()
        && ctx.pipeline().get("thorium_meter") == null) {
      ctx.pipeline().addFirst("thorium_meter", new LinkMeter.Handler());
    }
  }
}
