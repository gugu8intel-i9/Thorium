package dev.thorium.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Draws the player's own crosshair out of plain rectangles. */
public final class CrosshairPainter {
   private static final int EDGE = 0xFF000000;

   private CrosshairPainter() {
   }

   public static void draw(GuiGraphicsExtractor g, int x, int y) {
      if (Features.CROSSHAIR.border.get()) {
         parts(g, x, y, 1, EDGE);
      }
      parts(g, x, y, 0, Features.CROSSHAIR.colour.get());
   }

   private static void parts(GuiGraphicsExtractor g, int x, int y, int grow, int colour) {
      Features.Crosshair c = Features.CROSSHAIR;
      int size = c.size.get();
      int gap = c.gap.get();
      int thick = c.thickness.get();
      int from = -(thick / 2);
      int to = from + thick;
      int shape = c.shape.get();
      if (shape == 0 || shape == 2) {
         box(g, x - gap - size + from + 1, y + from, x - gap + from + 1, y + to, grow, colour);
         box(g, x + gap + to - 1, y + from, x + gap + size + to - 1, y + to, grow, colour);
         box(g, x + from, y - gap - size + from + 1, x + to, y - gap + from + 1, grow, colour);
         box(g, x + from, y + gap + to - 1, x + to, y + gap + size + to - 1, grow, colour);
      }
      if (shape == 1 || shape == 2) {
         box(g, x + from, y + from, x + to, y + to, grow, colour);
      }
      if (shape == 3) {
         int steps = Math.max(12, size * 8);
         for (int i = 0; i < steps; i++) {
            double angle = 2.0 * Math.PI * i / steps;
            int px = x + (int)Math.round(Math.cos(angle) * size);
            int py = y + (int)Math.round(Math.sin(angle) * size);
            box(g, px + from, py + from, px + to, py + to, grow, colour);
         }
      }
   }

   private static void box(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int grow, int colour) {
      if (x1 > x0 && y1 > y0) {
         g.fill(x0 - grow, y0 - grow, x1 + grow, y1 + grow, colour);
      }
   }
}
