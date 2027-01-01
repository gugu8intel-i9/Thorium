package dev.thorium.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.thorium.client.Feature;
import dev.thorium.client.Glass;
import dev.thorium.client.Lettering;
import dev.thorium.client.Profiles;
import dev.thorium.client.ThoriumClient;
import dev.thorium.client.hud.HudItem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Drag the on-screen displays around, pull a corner or scroll to resize, right click for settings.
 */
public final class HudEditorScreen extends PageScreen {
  private static final int SNAP = 4;
  private static final int EDGE = 4;
  private static final int HANDLE = 5;
  private static final float SCROLL_STEP = 0.1F;
  private static final int NONE = -1;
  private final Screen parent;
  @Nullable private HudItem picked;
  private double grabX;
  private double grabY;
  private boolean grabbed;
  private int guideX = NONE;
  private int guideY = NONE;

  HudEditorScreen(Screen parent) {
    super(Component.literal("Move HUD"));
    this.parent = parent;
  }

  private static List<HudItem> items() {
    return ThoriumClient.huds().stream().filter(Feature::on).toList();
  }

  @Override
  void page(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    List<HudItem> items = items();
    if (!this.dragging()) {
      this.grabbed = false;
      this.guideX = NONE;
      this.guideY = NONE;
    }
    for (HudItem item : items) {
      item.show(g, this.minecraft, true);
      int x = item.left(this.width);
      int y = item.top(this.height);
      int width = item.scaledWidth();
      int height = item.scaledHeight();
      boolean active = item.equals(this.picked);
      Glass.ring(
          g,
          x - 1,
          y - 1,
          width + 2,
          height + 2,
          Math.round(8 * item.scale()),
          active || this.over(mouseX, mouseY, x, y, width, height) ? Paint.accent() : 0x60FFFFFF);
      this.zone(x, y, width, height, true, (mx, my) -> this.drag(item, mx, my));
      if (active) {
        Glass.flat(
            g,
            x + width - HANDLE + 1,
            y + height - HANDLE + 1,
            HANDLE + 1,
            HANDLE + 1,
            3,
            0xFFFFFFFF);
        Glass.flat(
            g,
            x + width - HANDLE + 2,
            y + height - HANDLE + 2,
            HANDLE - 1,
            HANDLE - 1,
            2,
            Paint.accent());
        this.zone(
            x + width - HANDLE,
            y + height - HANDLE,
            HANDLE + 3,
            HANDLE + 3,
            true,
            (mx, my) -> this.resize(item, mx, x));
      }
    }
    if (this.guideX != NONE) {
      g.fill(this.guideX, 0, this.guideX + 1, this.height, Paint.accent());
    }
    if (this.guideY != NONE) {
      g.fill(0, this.guideY, this.width, this.guideY + 1, Paint.accent());
    }
    this.toolbar(g, mouseX, mouseY, items.isEmpty());
  }

  private void toolbar(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean empty) {
    if (this.dragging()) {
      return;
    }
    int middle = this.width / 2;
    int y = this.height / 2 - 52;
    String help =
        empty
            ? "Switch something on in the HUD tab first"
            : "Drag to move. Scroll to resize. Right click for settings.";
    int helpWidth = Lettering.width(this.font, help) + 24;
    Glass.thickPane(g, middle - helpWidth / 2, y, helpWidth, 46, 12, Paint.panel());
    Paint.middle(g, this.font, help, middle, y + 7, Paint.text());
    this.button(g, mouseX, mouseY, "Done", middle - 74, y + 22, 60, 18, true, this::onClose);
    this.button(
        g,
        mouseX,
        mouseY,
        "Reset places",
        middle - 8,
        y + 22,
        82,
        18,
        false,
        () -> items().forEach(HudItem::resetPlace));
  }

  private void drag(HudItem item, double mouseX, double mouseY) {
    if (!this.grabbed) {
      this.grabbed = true;
      this.picked = item;
      this.grabX = mouseX - item.left(this.width);
      this.grabY = mouseY - item.top(this.height);
      return;
    }
    int width = item.scaledWidth();
    int height = item.scaledHeight();
    int x = (int) Math.round(mouseX - this.grabX);
    int y = (int) Math.round(mouseY - this.grabY);
    int bestX = SNAP + 1;
    int bestY = SNAP + 1;
    int snapX = x;
    int snapY = y;
    this.guideX = NONE;
    this.guideY = NONE;
    // Each line another edge or the middle can sit on: {the line, where the item's corner goes
    // then}.
    for (int[] line : this.lines(item, width, this.width, true)) {
      if (Math.abs(line[1] - x) < bestX) {
        bestX = Math.abs(line[1] - x);
        snapX = line[1];
        this.guideX = line[0];
      }
    }
    for (int[] line : this.lines(item, height, this.height, false)) {
      if (Math.abs(line[1] - y) < bestY) {
        bestY = Math.abs(line[1] - y);
        snapY = line[1];
        this.guideY = line[0];
      }
    }
    item.moveTo(
        Math.clamp(snapX, 0, Math.max(0, this.width - width)),
        Math.clamp(snapY, 0, Math.max(0, this.height - height)),
        this.width,
        this.height);
  }

  private List<int[]> lines(HudItem moving, int size, int screen, boolean across) {
    List<int[]> lines = new ArrayList<>();
    lines.add(new int[] {EDGE, EDGE});
    lines.add(new int[] {screen - EDGE, screen - EDGE - size});
    lines.add(new int[] {screen / 2, (screen - size) / 2});
    for (HudItem other : items()) {
      if (!other.equals(moving)) {
        int from = across ? other.left(screen) : other.top(screen);
        int to = from + (across ? other.scaledWidth() : other.scaledHeight());
        lines.add(new int[] {from, from});
        lines.add(new int[] {to, to - size});
        lines.add(new int[] {to + 2, to + 2});
        lines.add(new int[] {from - 2, from - 2 - size});
      }
    }
    return lines;
  }

  private void resize(HudItem item, double mouseX, int left) {
    item.setScale((float) (mouseX - left) / Math.max(1, item.width()));
    item.moveTo(left, item.top(this.height), this.width, this.height);
  }

  @Nullable
  private HudItem at(double x, double y) {
    for (HudItem item : items().reversed()) {
      int left = item.left(this.width);
      int top = item.top(this.height);
      if (x >= left && x < left + item.scaledWidth() && y >= top && y < top + item.scaledHeight()) {
        return item;
      }
    }
    return null;
  }

  @Override
  public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
    HudItem item = this.at(event.x(), event.y());
    if (event.isRightMouse() && item != null) {
      this.minecraft.gui.setScreen(new MenuScreen(this, item));
      return true;
    }
    return super.mouseClicked(event, doubleClick);
  }

  @Override
  public boolean mouseScrolled(double x, double y, double dx, double dy) {
    HudItem item = this.at(x, y);
    if (item != null) {
      this.picked = item;
      item.setScale(item.scale() + (float) Math.signum(dy) * SCROLL_STEP);
    }
    return true;
  }

  @Override
  public boolean keyPressed(KeyEvent event) {
    HudItem item = this.picked;
    if (item != null) {
      int dx =
          event.key() == InputConstants.KEY_LEFT
              ? -1
              : event.key() == InputConstants.KEY_RIGHT ? 1 : 0;
      int dy =
          event.key() == InputConstants.KEY_UP
              ? -1
              : event.key() == InputConstants.KEY_DOWN ? 1 : 0;
      if (dx != 0 || dy != 0) {
        item.moveTo(
            item.left(this.width) + dx, item.top(this.height) + dy, this.width, this.height);
        return true;
      }
    }
    return super.keyPressed(event);
  }

  @Override
  public void onClose() {
    this.minecraft.gui.setScreen(this.parent);
  }

  @Override
  public void removed() {
    Profiles.save();
  }
}
