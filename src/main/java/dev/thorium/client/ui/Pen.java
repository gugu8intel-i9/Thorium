package dev.thorium.client.ui;

import dev.thorium.client.Box;
import dev.thorium.client.Glass;
import dev.thorium.client.Lettering;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Draws the few shapes the menu is made of, and knows where the mouse is. */
record Pen(GuiGraphicsExtractor g, int mouseX, int mouseY, Motion motion) {
  private static final String CUT = "...";
  private static final int CARD_RADIUS = 8;

  void text(String text, int x, int y, int colour) {
    Lettering.draw(this.g, x, y, new Lettering.Line(text, colour, false));
  }

  void middle(String text, int x, int y, int colour) {
    this.text(text, x - Lettering.width(text) / 2, y, colour);
  }

  /** Draws something shifted by part of a unit, which boxes can't say. */
  void shifted(float across, float down, Runnable drawing) {
    this.g.pose().pushMatrix();
    this.g.pose().translate(across, down);
    drawing.run();
    this.g.pose().popMatrix();
  }

  /** A plain card. */
  void card(Box box) {
    Glass.card(this.g, box, CARD_RADIUS, Paint.card());
  }

  /** A card that lights up slowly; {@code of} is what it belongs to. */
  void card(Object of, Box box, boolean hover) {
    float light = this.motion.to(new Motion.Key(of, "light"), hover);
    Glass.card(this.g, box, CARD_RADIUS, Paint.mix(Paint.card(), Paint.cardHover(), light));
  }

  /** A card with its name on the left. */
  void row(Box box, String name) {
    this.card(box);
    this.text(name, box.x() + 7, box.y() + 7, Paint.text());
  }

  /** A switch whose knob slides across; {@code of} is what it belongs to. */
  void toggle(Object of, Box place, boolean on) {
    float part = this.motion.to(new Motion.Key(of, "toggle"), on);
    int back = Paint.mix(Paint.track(), Paint.accent(), part);
    Glass.card(this.g, new Box(place.x(), place.y() - 1, 22, 12), 6, back);
    Box knob = new Box(place.x() + 1, place.y(), 10, 10);
    this.shifted(part * 10.0F, 0.0F, () -> Glass.flat(this.g, knob, 5, Paint.WHITE));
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
