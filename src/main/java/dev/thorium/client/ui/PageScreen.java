package dev.thorium.client.ui;

import dev.thorium.client.Glass;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** A screen that says what is clickable while it draws, so what you see and what you can click always agree. */
abstract class PageScreen extends Screen {
   /** What to do with a press at x, y; with drag, also for every move until the button is let go. */
   interface Press {
      void at(double x, double y);
   }

   private record Zone(int x0, int y0, int x1, int y1, boolean drag, Press press) {
      boolean has(double x, double y) {
         return x >= this.x0 && x < this.x1 && y >= this.y0 && y < this.y1;
      }
   }

   private final List<Zone> zones = new ArrayList<>();
   @Nullable
   private Press dragged;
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

   abstract void page(GuiGraphicsExtractor g, int mouseX, int mouseY);

   @Override
   public final void extractRenderState(GuiGraphicsExtractor g) {
      this.zones.clear();
      this.page(g, g.mouseX(), g.mouseY());
   }

   /** Until {@link #unclip}, draws and takes clicks only between these heights. */
   final void clip(GuiGraphicsExtractor g, int x0, int top, int x1, int bottom) {
      g.enableScissor(x0, top, x1, bottom);
      Glass.clip(new ScreenRectangle(x0, top, x1 - x0, bottom - top));
      this.clipTop = top;
      this.clipBottom = bottom;
   }

   final void unclip(GuiGraphicsExtractor g) {
      g.disableScissor();
      Glass.clip(null);
      this.clipTop = Integer.MIN_VALUE;
      this.clipBottom = Integer.MAX_VALUE;
   }

   final void zone(int x, int y, int width, int height, boolean drag, Press press) {
      int top = Math.max(y, this.clipTop);
      int bottom = Math.min(y + height, this.clipBottom);
      if (bottom > top) {
         this.zones.add(new Zone(x, top, x + width, bottom, drag, press));
      }
   }

   final void click(int x, int y, int width, int height, Runnable action) {
      this.zone(x, y, width, height, false, (mx, my) -> action.run());
   }

   final boolean over(int mouseX, int mouseY, int x, int y, int width, int height) {
      return mouseX >= x && mouseX < x + width && mouseY >= Math.max(y, this.clipTop) && mouseY < Math.min(y + height, this.clipBottom);
   }

   final void button(GuiGraphicsExtractor g, int mouseX, int mouseY, String label, int x, int y, int width, int height, boolean strong, Runnable action) {
      boolean hover = this.over(mouseX, mouseY, x, y, width, height);
      Glass.card(g, x, y, width, height, height / 2, strong ? Paint.accent() : hover ? Paint.cardHover() : Paint.card());
      Paint.middle(g, this.font, Paint.fit(this.font, label, width - 8), x + width / 2, y + (height - 8) / 2, strong ? 0xFFFFFFFF : Paint.text());
      this.click(x, y, width, height, action);
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      if (event.isLeftMouse()) {
         // The last one drawn is on top.
         for (Zone zone : this.zones.reversed()) {
            if (zone.has(event.x(), event.y())) {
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
