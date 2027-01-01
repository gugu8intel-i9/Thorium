package dev.thorium.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.thorium.client.Box;
import dev.thorium.client.Feature;
import dev.thorium.client.Glass;
import dev.thorium.client.Lettering;
import dev.thorium.client.Profiles;
import dev.thorium.client.ThoriumClient;
import dev.thorium.client.hud.HudItem;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Drag the on-screen displays around, pull a corner or scroll to resize, right click for settings.
 */
public final class HudEditorScreen extends PageScreen {
  private static final int HANDLE = 5;
  private static final float SCROLL_STEP = 0.1F;
  private static final int RADIUS = 8;
  private static final int RING = 0x60FFFFFF;
  private final Screen parent;
  @Nullable private HudItem picked;
  private double grabX;
  private double grabY;
  private boolean grabbed;
  private int guideX = Snap.NONE;
  private int guideY = Snap.NONE;

  HudEditorScreen(Screen parent) {
    super(Component.literal("Move HUD"));
    this.parent = parent;
  }

  private static List<HudItem> items() {
    return ThoriumClient.huds().stream().filter(Feature::on).toList();
  }

  @Override
  void page(Pen pen) {
    if (!this.dragging()) {
      this.grabbed = false;
      this.guideX = Snap.NONE;
      this.guideY = Snap.NONE;
    }
    List<HudItem> items = items();
    for (HudItem item : items) {
      int x = item.left(this.width);
      int y = item.top(this.height);
      pen.shifted(
          this.behind(pen, item, "x", x),
          this.behind(pen, item, "y", y),
          () -> {
            item.show(pen.g(), this.minecraft, true);
            this.frame(pen, item);
          });
    }
    if (this.guideX != Snap.NONE) {
      pen.g().fill(this.guideX, 0, this.guideX + 1, this.height, Paint.accent());
    }
    if (this.guideY != Snap.NONE) {
      pen.g().fill(0, this.guideY, this.width, this.guideY + 1, Paint.accent());
    }
    float shown = pen.motion().to("toolbar", !this.dragging());
    if (shown > 0.0F) {
      this.popping(pen, () -> Glass.faded(shown, () -> this.toolbar(pen, items.isEmpty())));
    }
  }

  /** How far an item still is from its place. One in the player's hand keeps up with it. */
  private float behind(Pen pen, HudItem item, String way, int place) {
    Motion.Key key = new Motion.Key(item, way);
    if (this.dragging() && item.equals(this.picked)) {
      pen.motion().put(key, place);
    }
    return pen.motion().to(key, place) - place;
  }

  private Box boxOf(HudItem item) {
    return new Box(
        item.left(this.width), item.top(this.height), item.scaledWidth(), item.scaledHeight());
  }

  private void frame(Pen pen, HudItem item) {
    Box box = this.boxOf(item);
    boolean active = item.equals(this.picked);
    float light = pen.motion().to(item, active || this.over(pen, box));
    int colour = Paint.mix(RING, Paint.accent(), light);
    Glass.ring(pen.g(), box.grow(1), Math.round(RADIUS * item.scale()), colour);
    this.drag(box, (x, y) -> this.move(item, x, y));
    if (active) {
      Box handle = new Box(box.right() - HANDLE, box.bottom() - HANDLE, HANDLE, HANDLE);
      Glass.flat(pen.g(), new Box(handle.x() + 1, handle.y() + 1, 6, 6), 3, Paint.WHITE);
      Glass.flat(pen.g(), new Box(handle.x() + 2, handle.y() + 2, 4, 4), 2, Paint.accent());
      this.drag(new Box(handle.x(), handle.y(), 8, 8), (x, y) -> this.resize(item, x, box.x()));
    }
  }

  private void toolbar(Pen pen, boolean empty) {
    String help =
        empty
            ? "Switch something on in the HUD tab first"
            : "Drag to move. Scroll to resize. Right click for settings.";
    int middle = this.width / 2;
    int y = this.height / 2 - 52;
    int helpWidth = Lettering.width(help) + 24;
    Glass.thickPane(pen.g(), new Box(middle - helpWidth / 2, y, helpWidth, 46), 12, Paint.panel());
    pen.middle(help, middle, y + 7, Paint.text());
    this.button(pen, new Box(middle - 74, y + 22, 60, 18), new Button("Done", true, this::onClose));
    this.button(
        pen,
        new Box(middle - 8, y + 22, 82, 18),
        new Button("Reset places", false, () -> items().forEach(HudItem::resetPlace)));
  }

  private void move(HudItem item, double mouseX, double mouseY) {
    if (!this.grabbed) {
      this.grabbed = true;
      this.picked = item;
      this.grabX = mouseX - item.left(this.width);
      this.grabY = mouseY - item.top(this.height);
      return;
    }
    Snap across = new Snap((int) Math.round(mouseX - this.grabX), item.scaledWidth());
    Snap down = new Snap((int) Math.round(mouseY - this.grabY), item.scaledHeight());
    across.screen(this.width);
    down.screen(this.height);
    for (HudItem other : items()) {
      if (!other.equals(item)) {
        Box box = this.boxOf(other);
        across.item(box.x(), box.right());
        down.item(box.y(), box.bottom());
      }
    }
    this.guideX = across.guide();
    this.guideY = down.guide();
    this.moveInside(item, across.place(), down.place());
  }

  private void moveInside(HudItem item, int x, int y) {
    item.moveTo(
        Math.clamp(x, 0, Math.max(0, this.width - item.scaledWidth())),
        Math.clamp(y, 0, Math.max(0, this.height - item.scaledHeight())),
        this.width,
        this.height);
  }

  private void resize(HudItem item, double mouseX, int left) {
    item.setScale((float) (mouseX - left) / Math.max(1, item.width()));
    item.moveTo(left, item.top(this.height), this.width, this.height);
  }

  @Nullable
  private HudItem at(double x, double y) {
    for (HudItem item : items().reversed()) {
      if (this.boxOf(item).has(x, y)) {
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
    if (item == null) {
      return super.keyPressed(event);
    }
    int x = item.left(this.width);
    int y = item.top(this.height);
    switch (event.key()) {
      case InputConstants.KEY_LEFT -> this.moveInside(item, x - 1, y);
      case InputConstants.KEY_RIGHT -> this.moveInside(item, x + 1, y);
      case InputConstants.KEY_UP -> this.moveInside(item, x, y - 1);
      case InputConstants.KEY_DOWN -> this.moveInside(item, x, y + 1);
      default -> {
        return super.keyPressed(event);
      }
    }
    return true;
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
