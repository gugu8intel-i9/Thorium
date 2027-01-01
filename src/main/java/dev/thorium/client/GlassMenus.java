package dev.thorium.client;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.resources.Identifier;

/**
 * Draws Minecraft's own buttons, boxes and pop-ups as glass, going by the name of the picture it
 * asks for.
 */
public final class GlassMenus {
  private static final int LABEL = 0xFF404040;
  private static final int TOAST_TITLE = 0xFF500050;
  private static final int TIMER = 0xFF7F7F7F;
  private static final int BLACK = 0xFF000000;
  private static boolean toasts;

  private GlassMenus() {}

  /** Messages in the corner are about to be drawn, or done. */
  public static void drawingToasts(boolean now) {
    toasts = now;
  }

  /** Draws glass in place of this picture; false when it isn't one that turns to glass. */
  public static boolean sprite(GuiGraphicsExtractor g, Identifier id, Box box, int colour) {
    if (!Features.GLASS_MENUS.on() || !Identifier.DEFAULT_NAMESPACE.equals(id.getNamespace())) {
      return false;
    }
    Consumer<GlassLooks.Spot> look = GlassLooks.of(id.getPath());
    if (look == null || !wanted(id.getPath())) {
      return false;
    }
    look.accept(new GlassLooks.Spot(g, box, (colour >>> 24) / 255.0F));
    return true;
  }

  private static boolean wanted(String name) {
    return switch (name.substring(0, name.indexOf('/'))) {
      case "widget" -> Features.GLASS_MENUS.buttons.get();
      case "container", "recipe_book" -> Features.GLASS_MENUS.inventories.get();
      case "hud" -> Features.GLASS_BARS.hotbar();
      default -> Features.GLASS_MENUS.popups.get();
    };
  }

  /** Labels made for a light grey panel, in a colour that reads on glass. */
  public static int textColour(int colour) {
    if (!Features.GLASS_MENUS.on()) {
      return colour;
    }
    return switch (colour) {
      case LABEL -> inInventory() ? 0xFFE9EDF2 : colour;
      case TIMER -> inInventory() ? 0xFFC9D0D8 : colour;
      case TOAST_TITLE -> onToast() ? 0xFFE6C2FF : colour;
      case BLACK -> onToast() ? 0xFFE4E9EE : colour;
      default -> colour;
    };
  }

  private static boolean onToast() {
    return toasts && Features.GLASS_MENUS.popups.get();
  }

  private static boolean inInventory() {
    return Features.GLASS_MENUS.inventories.get()
        && Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?>;
  }
}
