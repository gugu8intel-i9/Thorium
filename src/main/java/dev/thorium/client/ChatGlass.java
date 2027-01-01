package dev.thorium.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/** Gathers the chat's visible lines and puts a single pane of glass behind them. */
public final class ChatGlass {
   private static final int LEFT = 8;
   private static final int PADDING = 3;
   /** A line gives up its place in the pane only once its text has all but faded, so the pane never shrinks past it. */
   private static final float FADED = 0.2F;
   @Nullable
   private static GuiGraphicsExtractor graphics;
   private static Font font;
   private static boolean open;
   private static int width;
   private static int bottom;
   private static float height;
   private static float shown;

   private ChatGlass() {
   }

   public static void begin(GuiGraphicsExtractor g, Font chatFont, boolean chatOpen) {
      if (Features.GLASS_BARS.chat()) {
         graphics = g;
         font = chatFont;
         open = chatOpen;
         width = 0;
         bottom = Integer.MIN_VALUE;
         height = 0.0F;
         shown = 0.0F;
      }
   }

   public static void end() {
      graphics = null;
   }

   public static float left(float normal) {
      return Features.GLASS_BARS.chat() ? LEFT : normal;
   }

   /** Takes one line into the pane; false when the chat should draw its own background. */
   public static boolean line(FormattedCharSequence text, int top, int right, int lineBottom, int colour) {
      if (graphics == null) {
         return false;
      }
      float background = Minecraft.getInstance().options.textBackgroundOpacity().get().floatValue();
      float visible = background <= 0.0F ? 0.0F : Math.min(1.0F, (colour >>> 24) / (255.0F * background));
      if (visible > 0.0F) {
         // Closed, the glass is only as wide as its text.
         width = Math.max(width, open ? right : Math.min(right, font.width(text)));
         bottom = Math.max(bottom, lineBottom);
         height += (lineBottom - top) * Math.min(1.0F, visible / FADED);
         shown = Math.max(shown, visible);
      }
      return true;
   }

   public static void draw() {
      if (graphics != null && shown > 0.0F) {
         int tall = Math.round(height) + 2 * PADDING - 1;
         Glass.fadingPane(
            graphics, -4 - PADDING + 1, bottom + PADDING - 1 - tall, width + 4 + 2 * PADDING, tall, 6, Features.GLASS_BARS.tint.get(), Math.min(1.0F, shown / FADED)
         );
      }
   }
}
