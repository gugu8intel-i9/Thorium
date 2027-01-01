package dev.thorium.mixin.net;

import dev.thorium.config.ThoriumConfig;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ClientCommonPacketListenerImpl.class})
public abstract class ClientCommonPacketListenerMixin {
   @Shadow
   public abstract void send(Packet<?> packet);

   @Inject(
      method = {"handleKeepAlive"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void thoriumKeepAlive(ClientboundKeepAlivePacket packet, CallbackInfo ci) {
      if (ThoriumConfig.get().latencyControl) {
         this.send(new ServerboundKeepAlivePacket(packet.getId()));
         ci.cancel();
      }
   }
}
