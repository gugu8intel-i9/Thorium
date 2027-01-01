package dev.thorium.client.ui;

import dev.thorium.client.Box;
import dev.thorium.client.Glass;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A screen that says what is clickable while it draws, so what you see and what you can click
 * always agree.
 */
abstract class PageScreen extends Screen {
  private static final int LETTER = 8;

  /** What to do with a press at x, y; with drag, also for every move until the button is let go. */
  interface Press {
    void at(double x, double y);
  }

  /** Something to click; a strong one is filled with the menu's main colour. */
  record Button(String label, boolean strong, Runnable action) {}

  private record Zone(Box box, boolean drag, Press press) {}

  private final List<Zone> zones = new ArrayList<>();
  @Nullable private Press dragged;
  private int clipTop = Integer.MIN_VALUE;
  private int clipBottom = Integer.MAX_VALUE;

  PageScreen(Component title) {
    super(title);
  }

  /** In a world, only a light veil: the glass blurs what is behind it by itself. */
  @Override
  public void extractBackground(GuiGraphicsExtractor g) {
    if (this.minecraft.level == null) {
      super.extractBackground(g);
    } else {
      g.fill(0, 0, this.width, this.height, 0x38000000);
    }
  }

  abstract void page(Pen pen);

  @Override
  public final void extractRenderState(GuiGraphicsExtractor g) {
    this.zones.clear();
    this.page(new Pen(g, g.mouseX(), g.mouseY()));
  }

  /** Until {@link #unclip}, draws and takes clicks only inside this. */
  final void clip(Pen pen, Box area) {
    pen.g().enableScissor(area.x(), area.y(), area.right(), area.bottom());
    this.clipTop = area.y();
    this.clipBottom = area.bottom();
  }

  final void unclip(Pen pen) {
    pen.g().disableScissor();
    this.clipTop = Integer.MIN_VALUE;
    this.clipBottom = Integer.MAX_VALUE;
  }

  private Box clipped(Box box) {
    int top = Math.max(box.y(), this.clipTop);
    int bottom = Math.min(box.bottom(), this.clipBottom);
    return new Box(box.x(), top, box.width(), bottom - top);
  }

  private void zone(Box box, boolean drag, Press press) {
    Box shown = this.clipped(box);
    if (shown.height() > 0) {
      this.zones.add(new Zone(shown, drag, press));
    }
  }

  final void drag(Box box, Press press) {
    this.zone(box, true, press);
  }

  final void click(Box box, Runnable action) {
    this.zone(box, false, (x, y) -> action.run());
  }

  final boolean over(Pen pen, Box box) {
    return this.clipped(box).has(pen.mouseX(), pen.mouseY());
  }

  final void button(Pen pen, Box box, Button button) {
    int plain = this.over(pen, box) ? Paint.cardHover() : Paint.card();
    Glass.card(pen.g(), box, box.height() / 2, button.strong ? Paint.accent() : plain);
    pen.middle(
        Pen.fit(button.label, box.width() - LETTER),
        box.x() + box.width() / 2,
        box.y() + (box.height() - LETTER) / 2,
        button.strong ? Paint.WHITE : Paint.text());
    this.click(box, button.action);
  }

  @Override
  public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
    if (event.isLeftMouse()) {
      // The last one drawn is on top.
      for (Zone zone : this.zones.reversed()) {
        if (zone.box.has(event.x(), event.y())) {
          this.dragged = zone.drag ? zone.press : null;
          zone.press.at(event.x(), event.y());
          return true;
        }
      }
    }
    return super.mouseClicked(event, doubleClick);
  }

  @Override
  public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
    if (this.dragged != null) {
      this.dragged.at(event.x(), event.y());
      return true;
    }
    return super.mouseDragged(event, dx, dy);
  }

  @Override
  public boolean mouseReleased(MouseButtonEvent event) {
    this.dragged = null;
    return super.mouseReleased(event);
  }

  final boolean dragging() {
    return this.dragged != null;
  }

  @Override
  public boolean isPauseScreen() {
    return false;
  }
}
