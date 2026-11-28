package dev.thorium.net;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.util.concurrent.atomic.AtomicLong;

public final class LinkMeter {
   public static final AtomicLong BYTES = new AtomicLong();
   public static final AtomicLong CHUNKS = new AtomicLong();

   private LinkMeter() {
   }

   public static final class Handler extends ChannelInboundHandlerAdapter {
      public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
         if (msg instanceof ByteBuf buf) {
            LinkMeter.BYTES.addAndGet(buf.readableBytes());
         }

         ctx.fireChannelRead(msg);
      }
   }
}
