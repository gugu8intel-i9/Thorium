package dev.thorium.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;

/** Draws the player's own crosshair out of plain rectangles. */
public final class CrosshairPainter {
  private static final int EDGE = 0xFF000000;
  private static final int CROSS = 0;
  private static final int DOT = 1;
  private static final int BOTH = 2;
  private static final int FEWEST_DOTS = 12;
  private static final int DOTS_FOR_SIZE = 8;

  private CrosshairPainter() {}

  /** Draws the player's own crosshair in the middle of the screen. */
  public static void draw(GuiGraphicsExtractor g) {
    Matrix3x2fStack pose = g.pose();
    pose.pushMatrix();
    pose.translate(Math.floorDiv(g.guiWidth(), 2), Math.floorDiv(g.guiHeight(), 2));
    if (Features.CROSSHAIR.border.get()) {
      parts(new Brush(g, 1, EDGE));
    }
    parts(new Brush(g, 0, Features.CROSSHAIR.colour.get()));
    pose.popMatrix();
  }

  private record Brush(GuiGraphicsExtractor g, int grow, int colour) {
    void fill(int x, int y, int width, int height) {
      this.g.fill(
          x - this.grow, y - this.grow, x + width + this.grow, y + height + this.grow, this.colour);
    }
  }

  /** Around 0, 0. */
  private static void parts(Brush brush) {
    int thick = Features.CROSSHAIR.thickness.get();
    int from = -(thick / 2);
    switch (Features.CROSSHAIR.shape.get()) {
      case CROSS -> arms(brush, thick, from);
      case DOT -> brush.fill(from, from, thick, thick);
      case BOTH -> {
        arms(brush, thick, from);
        brush.fill(from, from, thick, thick);
      }
      default -> circle(brush, thick, from);
    }
  }

  private static void arms(Brush brush, int thick, int from) {
    int size = Features.CROSSHAIR.size.get();
    int gap = Features.CROSSHAIR.gap.get();
    int before = from + 1 - gap - size;
    int after = from + thick - 1 + gap;
    brush.fill(before, from, size, thick);
    brush.fill(after, from, size, thick);
    brush.fill(from, before, thick, size);
    brush.fill(from, after, thick, size);
  }

  private static void circle(Brush brush, int thick, int from) {
    int size = Features.CROSSHAIR.size.get();
    int steps = Math.max(FEWEST_DOTS, size * DOTS_FOR_SIZE);
    for (int i = 0; i < steps; i++) {
      double angle = 2.0 * Math.PI * i / steps;
      int x = (int) Math.round(Math.cos(angle) * size);
      int y = (int) Math.round(Math.sin(angle) * size);
      brush.fill(x + from, y + from, thick, thick);
    }
  }
}
