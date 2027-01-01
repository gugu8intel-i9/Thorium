package dev.thorium.client.ui;

import dev.thorium.client.Box;
import dev.thorium.client.Glass;
import dev.thorium.client.StillWorld;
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
abstract class PageScreen extends Screen implements StillWorld.Backdrop {
  private static final int LETTER = 8;
  private static final int VEIL = 0x38000000;
  private static final String OPEN = "open";
  private static final float GONE = 0.06F;

  /** How small it starts when it opens. */
  private static final float SMALL = 0.9F;

  /** What to do with a press at x, y; with drag, also for every move until the button is let go. */
  interface Press {
    void at(double x, double y);
  }

  /** Something to click; a strong one is filled with the menu's main colour. */
  record Button(String label, boolean strong, Runnable action) {}

  private record Zone(Box box, boolean drag, Press press) {}

  private final List<Zone> zones = new ArrayList<>();
  private final Motion motion = new Motion();
  private long lastFrame;
  private boolean closing;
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
      float open = this.motion.to(OPEN, !this.closing);
      Glass.faded(open, () -> g.fill(0, 0, this.width, this.height, Glass.faded(VEIL)));
    }
  }

  abstract void page(Pen pen);

  @Override
  public final void extractRenderState(GuiGraphicsExtractor g) {
    this.zones.clear();
    long now = System.nanoTime();
    this.motion.pass((now - this.lastFrame) / 1.0E9F);
    this.lastFrame = now;
    this.page(new Pen(g, g.mouseX(), g.mouseY(), this.motion));
  }

  /** Draws something that grows out of the middle of the screen, and back into it at the end. */
  final void popping(Pen pen, Runnable drawing) {
    float open = this.motion.to(OPEN, !this.closing);
    float size = SMALL + (1.0F - SMALL) * open;
    pen.g().pose().pushMatrix();
    pen.g().pose().scaleAround(size, this.width * 0.5F, this.height * 0.5F);
    Glass.faded(open, drawing);
    pen.g().pose().popMatrix();
  }

  /** Starts a gliding number over from 0. */
  final void start(String what) {
    this.motion.put(what, 0.0F);
  }

  @Override
  public void added() {
    this.motion.clear();
    this.motion.put(OPEN, 0.0F);
    this.closing = false;
    this.lastFrame = System.nanoTime();
  }

  /** Goes back to the game once it has faded away; asked twice, at once. */
  final void fadeAway() {
    if (this.closing) {
      this.minecraft.gui.setScreen(null);
    }
    this.closing = true;
  }

  @Override
  public void tick() {
    if (this.closing && this.motion.to(OPEN, false) < GONE) {
      this.minecraft.gui.setScreen(null);
    }
  }

  @Override
  public boolean moving() {
    return this.motion.moving() || this.dragging();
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
    float light = pen.motion().to(new Motion.Key(box, button.label), this.over(pen, box));
    int plain = Paint.mix(Paint.card(), Paint.cardHover(), light);
    int strong = Paint.mix(Paint.accent(), Paint.WHITE, light * 0.2F);
    Glass.card(pen.g(), box, box.height() / 2, button.strong ? strong : plain);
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
