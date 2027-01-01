package dev.thorium.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/**
 * Thorium's rounded letters (Comfortaa), drawn at the size they appear on screen so they stay
 * sharp.
 */
public final class Lettering {
  /** Anything after this in a text is drawn fainter: "60" + UNIT + "FPS". */
  static final char UNIT = '\t';

  private static final int[] SHARPNESS = {1, 2, 3, 4, 5, 6, 8};
  private static final Style[] STYLES = new Style[SHARPNESS.length];
  private static final int FAINT = 0xE1E7EF;

  static {
    for (int i = 0; i < STYLES.length; i++) {
      STYLES[i] =
          Style.EMPTY.withFont(
              new FontDescription.Resource(ThoriumClient.id("glass_" + SHARPNESS[i])));
    }
  }

  /** How much smaller or larger than usual the screen being laid out is. */
  private static float screenScale = 1.0F;

  /** One line of text and how to draw it. */
  public record Line(String text, int colour, boolean shadow) {}

  private Lettering() {}

  /** Measures text for a screen drawn at this scale, until set back to 1. */
  public static void measureAt(float scale) {
    screenScale = scale;
  }

  /** The font to draw with where Minecraft asks for {@code asked}. */
  public static FontDescription instead(FontDescription asked) {
    return Features.ROUND_TEXT.on() && FontDescription.DEFAULT.equals(asked)
        ? style(screenScale).getFont()
        : asked;
  }

  /** The same text, in letters that stay sharp when drawn at this scale. */
  public static FormattedCharSequence sharp(FormattedCharSequence text, float scale) {
    if (scale == 1.0F || !Features.ROUND_TEXT.on()) {
      return text;
    }
    FontDescription letters = style(scale).getFont();
    return sink ->
        text.accept((at, style, letter) ->
            sink.accept(
                at,
                FontDescription.DEFAULT.equals(style.getFont()) ? style.withFont(letters) : style,
                letter));
  }

  private static Style style(float scale) {
    float wanted = Minecraft.getInstance().getWindow().getGuiScale() * scale;
    int i = 0;
    while (i < SHARPNESS.length - 1 && SHARPNESS[i] < wanted - 0.01F) {
      i++;
    }
    return STYLES[i];
  }

  /** Text in Thorium's own typeface. */
  public static Component of(String text) {
    return of(text, 1.0F);
  }

  private static Component of(String text, float scale) {
    Style style = style(scale);
    int unit = text.indexOf(UNIT);
    if (unit < 0) {
      return Component.literal(text).setStyle(style);
    }
    MutableComponent whole = Component.literal(text.substring(0, unit) + " ").setStyle(style);
    return whole.append(
        Component.literal(text.substring(unit + 1)).setStyle(style.withColor(FAINT)));
  }

  /** How wide text comes out. */
  public static int width(String text) {
    return font().width(of(text));
  }

  /** Draws a line of text from its top left corner. */
  public static void draw(GuiGraphicsExtractor g, int x, int y, Line line) {
    int colour = Glass.faded(line.colour);
    if (colour >>> 24 > 3) {
      g.text(font(), of(line.text, g.pose().m00()), x, y, colour, line.shadow);
    }
  }

  private static Font font() {
    return Minecraft.getInstance().font;
  }
}
