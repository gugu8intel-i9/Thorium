package dev.thorium.client;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.jspecify.annotations.Nullable;

/** Adds the time to chat messages and joins a message that repeats the one before it. */
public final class ChatExtras {
  private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
  private static String lastText = "";
  @Nullable private static Component lastShown;
  private static int repeats;

  /** The message to show, and whether it takes the place of the one before. */
  public record Result(Component message, boolean replacesLast) {}

  private ChatExtras() {}

  private static Style copy(String text) {
    return Style.EMPTY
        .withColor(ChatFormatting.DARK_GRAY)
        .withClickEvent(new ClickEvent.CopyToClipboard(text))
        .withHoverEvent(new HoverEvent.ShowText(Component.translatable("chat.copy.click")));
  }

  /**
   * Returns what to show for a message, {@code newest} being what the chat shows as its newest one
   * now.
   */
  public static Result dress(Component message, @Nullable Component newest) {
    String text = message.getString();
    boolean repeat =
        Features.CHAT.stack.get()
            && newest != null
            && newest.equals(lastShown)
            && text.equals(lastText);
    repeats = repeat ? repeats + 1 : 1;
    MutableComponent shown = Component.empty();
    if (Features.CHAT.times.get()) {
      shown.append(
          Component.literal("[" + LocalTime.now(ZoneId.systemDefault()).format(TIME) + "] ")
              .withStyle(copy(text)));
    }
    shown.append(message);
    if (repeats > 1) {
      shown.append(Component.literal(" (x" + repeats + ")").withStyle(ChatFormatting.GRAY));
    }
    lastText = text;
    lastShown = shown;
    return new Result(shown, repeat);
  }
}
