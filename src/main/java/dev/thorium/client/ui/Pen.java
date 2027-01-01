package dev.thorium.client.ui;

import dev.thorium.client.Box;
import dev.thorium.client.Glass;
import dev.thorium.client.Lettering;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Draws the few shapes the menu is made of, and knows where the mouse is. */
record Pen(GuiGraphicsExtractor g, int mouseX, int mouseY) {
  private static final String CUT = "...";
  private static final int CARD_RADIUS = 8;

  void text(String text, int x, int y, int colour) {
    Lettering.draw(this.g, x, y, new Lettering.Line(text, colour, false));
  }

  void middle(String text, int x, int y, int colour) {
    this.text(text, x - Lettering.width(text) / 2, y, colour);
  }

  void card(Box box, boolean hover) {
    Glass.card(this.g, box, CARD_RADIUS, hover ? Paint.cardHover() : Paint.card());
  }

  /** A card with its name on the left. */
  void row(Box box, String name) {
    this.card(box, false);
    this.text(name, box.x() + 7, box.y() + 7, Paint.text());
  }

  void toggle(int x, int y, boolean on) {
    Glass.card(this.g, new Box(x, y - 1, 22, 12), 6, on ? Paint.accent() : Paint.track());
    Glass.flat(this.g, new Box(on ? x + 11 : x + 1, y, 10, 10), 5, Paint.WHITE);
  }

  static String fit(String text, int width) {
    if (Lettering.width(text) <= width) {
      return text;
    }
    int end = text.length();
    while (end > 0 && Lettering.width(text.substring(0, end) + CUT) > width) {
      end--;
    }
    return text.substring(0, end).stripTrailing() + CUT;
  }
}
