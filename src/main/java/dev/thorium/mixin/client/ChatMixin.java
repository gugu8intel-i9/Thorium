package dev.thorium.mixin.client;

import dev.thorium.client.ChatExtras;
import dev.thorium.client.Features;
import java.util.List;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ChatComponent.class)
public abstract class ChatMixin {
   @Shadow
   @Final
   private List<GuiMessage> allMessages;

   @Shadow
   @Final
   private List<GuiMessage.Line> trimmedMessages;

   @ModifyVariable(method = "addMessage", at = @At("HEAD"), argsOnly = true, ordinal = 0)
   private Component thorium$dress(Component message) {
      if (!Features.CHAT.on()) {
         return message;
      }
      GuiMessage last = this.allMessages.isEmpty() ? null : this.allMessages.getFirst();
      ChatExtras.Result result = ChatExtras.dress(message, last == null ? null : last.content());
      if (result.replacesLast()) {
         this.allMessages.removeFirst();
         this.trimmedMessages.removeIf(line -> line.parent() == last);
      }
      return result.message();
   }
}
