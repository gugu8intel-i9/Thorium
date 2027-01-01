package dev.thorium.client;

import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Draws Minecraft's own buttons, boxes and pop-ups as glass, going by the name of the picture it
 * asks for.
 */
public final class GlassMenus {
  private static final int LABEL = 0xFF404040;
  private static final int TOAST_TITLE = 0xFF500050;
  private static final int TIMER = 0xFF7F7F7F;
  private static final int BLACK = 0xFF000000;
  private static final int EDGE = 0xB0FFFFFF;
  private static final int WELL = 0x50000000;
  private static final int TOOLTIP_MARGIN = 9;
  private static final Set<String> TOASTS =
      Set.of(
          "toast/advancement",
          "toast/recipe",
          "toast/system",
          "toast/tutorial",
          "toast/now_playing");
  private static boolean toasts;

  private static final class Icons {
    static final ItemStack BOOK = new ItemStack(Items.KNOWLEDGE_BOOK);
  }

  private GlassMenus() {}

  public static void drawingToasts(boolean now) {
    toasts = now;
  }

  private static int tint() {
    return Features.GLASS_MENUS.tint.get();
  }

  private static int faded(int colour, float shown) {
    return Math.round((colour >>> 24) * shown) << 24 | (colour & 0xFFFFFF);
  }

  /** Draws glass in place of this picture; false when it isn't one that turns to glass. */
  public static boolean sprite(
      GuiGraphicsExtractor g, Identifier id, int x, int y, int width, int height, int colour) {
    if (!Features.GLASS_MENUS.on() || !id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
      return false;
    }
    String name = id.getPath();
    float shown = (colour >>> 24) / 255.0F;
    int slash = name.indexOf('/');
    return switch (slash < 0 ? "" : name.substring(0, slash)) {
      case "widget" ->
          Features.GLASS_MENUS.buttons.get() && widget(g, name, x, y, width, height, shown);
      case "tooltip", "toast", "popup" ->
          Features.GLASS_MENUS.popups.get() && popup(g, name, x, y, width, height, shown);
      case "container", "recipe_book" ->
          Features.GLASS_MENUS.inventories.get() && container(g, name, x, y, width, height);
      case "hud" -> Features.GLASS_BARS.hotbar() && effect(g, name, x, y, width, height, shown);
      default -> false;
    };
  }

  private static boolean widget(
      GuiGraphicsExtractor g, String name, int x, int y, int width, int height, float shown) {
    switch (name) {
      case "widget/button", "widget/slider", "widget/tab" ->
          Glass.fadingPane(g, x, y, width, height, 7, tint(), shown);
      case "widget/button_highlighted",
          "widget/slider_highlighted",
          "widget/tab_highlighted",
          "widget/tab_selected" ->
          lit(g, x, y, width, height, 7, shown);
      case "widget/tab_selected_highlighted" -> lit(g, x, y, width, height, 7, shown);
      case "widget/button_disabled" ->
          Glass.card(g, x, y, width, height, 7, faded(0x40101418, shown));
      case "widget/slider_handle" ->
          knob(g, x + 1, y + 2, width - 2, height - 4, 0x60FFFFFF, shown);
      case "widget/slider_handle_highlighted" ->
          knob(g, x + 1, y + 2, width - 2, height - 4, 0x90FFFFFF, shown);
      case "widget/text_field" -> Glass.card(g, x, y, width, height, 6, faded(0x80101418, shown));
      case "widget/text_field_highlighted" -> {
        Glass.card(g, x, y, width, height, 6, faded(0x80101418, shown));
        Glass.ring(g, x, y, width, height, 6, faded(EDGE, shown));
      }
      case "widget/checkbox" -> Glass.fadingPane(g, x, y, width, height, 5, tint(), shown);
      case "widget/checkbox_highlighted" -> lit(g, x, y, width, height, 5, shown);
      case "widget/checkbox_selected", "widget/checkbox_selected_highlighted" -> {
        lit(g, x, y, width, height, 5, shown);
        Glass.flat(g, x + 4, y + 4, width - 8, height - 8, 3, faded(0xFFFFFFFF, shown));
      }
      case "widget/scroller" ->
          Glass.flat(g, x + 1, y, width - 2, height, 3, faded(0x90FFFFFF, shown));
      case "widget/scroller_background" ->
          Glass.flat(g, x + 1, y, width - 2, height, 3, faded(0x40000000, shown));
      default -> {
        return false;
      }
    }
    return true;
  }

  private static boolean popup(
      GuiGraphicsExtractor g, String name, int x, int y, int width, int height, float shown) {
    if (TOASTS.contains(name)) {
      Glass.fadingPane(g, x + 2, y + 2, width - 4, height - 4, 7, tint(), shown);
      return true;
    }
    switch (name) {
      // The picture has an empty margin around what shows.
      case "tooltip/background" ->
          Glass.fadingPane(
              g,
              x + TOOLTIP_MARGIN,
              y + TOOLTIP_MARGIN,
              width - 2 * TOOLTIP_MARGIN,
              height - 2 * TOOLTIP_MARGIN,
              5,
              0xA0101418,
              shown);
      case "tooltip/frame" -> {}
      case "popup/background" -> Glass.thickPane(g, x, y, width, height, 10, tint());
      default -> {
        return false;
      }
    }
    return true;
  }

  private static boolean container(
      GuiGraphicsExtractor g, String name, int x, int y, int width, int height) {
    switch (name) {
      case "container/slot" -> Glass.card(g, x, y, width, height, 4, WELL);
      case "container/slot_highlight_back" -> {
        Glass.flat(g, x + 3, y + 3, width - 6, height - 6, 4, 0x50FFFFFF);
        Glass.ring(g, x + 3, y + 3, width - 6, height - 6, 4, EDGE);
      }
      case "container/slot_highlight_front" -> {}
      case "container/stonecutter/recipe", "container/loom/pattern", "container/beacon/button" ->
          Glass.card(g, x, y, width, height, 4, 0x28FFFFFF);
      case "container/stonecutter/recipe_highlighted",
          "container/loom/pattern_highlighted",
          "container/beacon/button_highlighted" ->
          Glass.card(g, x, y, width, height, 4, 0x58FFFFFF);
      case "container/stonecutter/recipe_selected",
          "container/loom/pattern_selected",
          "container/beacon/button_selected" -> {
        Glass.flat(g, x, y, width, height, 4, 0x58FFFFFF);
        Glass.ring(g, x, y, width, height, 4, EDGE);
      }
      case "container/beacon/button_disabled" -> Glass.card(g, x, y, width, height, 4, WELL);
      case "container/enchanting_table/enchantment_slot_disabled" ->
          Glass.card(g, x, y, width, height, 4, 0x38101418);
      case "container/anvil/text_field" -> Glass.card(g, x, y, width, height, 4, 0x80101418);
      case "container/anvil/text_field_disabled" ->
          Glass.card(g, x, y, width, height, 4, 0x38101418);
      case "container/creative_inventory/scroller",
          "container/stonecutter/scroller",
          "container/loom/scroller",
          "container/villager/scroller" ->
          Glass.flat(g, x + 1, y, width - 2, height, 4, 0xA0FFFFFF);
      case "container/creative_inventory/scroller_disabled",
          "container/stonecutter/scroller_disabled",
          "container/loom/scroller_disabled",
          "container/villager/scroller_disabled" ->
          Glass.flat(g, x + 1, y, width - 2, height, 4, 0x40FFFFFF);
      case "container/inventory/effect_background",
          "container/inventory/effect_background_ambient",
          "recipe_book/overlay_recipe",
          "recipe_book/tab" ->
          Glass.pane(g, x, y, width, height, 6, tint());
      case "recipe_book/button" -> {
        Glass.card(g, x, y, width, height, 5, 0x30FFFFFF);
        g.item(Icons.BOOK, x + 2, y + 1);
      }
      case "recipe_book/button_highlighted" -> {
        lit(g, x, y, width, height, 5, 1.0F);
        g.item(Icons.BOOK, x + 2, y + 1);
      }
      case "recipe_book/tab_selected" -> lit(g, x, y, width, height, 6, 1.0F);
      case "recipe_book/slot_craftable", "recipe_book/slot_many_craftable" ->
          Glass.card(g, x, y, width, height, 5, 0x30FFFFFF);
      case "recipe_book/slot_uncraftable", "recipe_book/slot_many_uncraftable" ->
          Glass.card(g, x, y, width, height, 5, 0x60A02828);
      default -> {
        return tab(g, name, x, y, width);
      }
    }
    return true;
  }

  /** The creative inventory's tabs: 32 high, with part of it under the panel. */
  private static boolean tab(GuiGraphicsExtractor g, String name, int x, int y, int width) {
    if (!name.startsWith("container/creative_inventory/tab_")) {
      return false;
    }
    int top = name.contains("tab_top") ? y + 1 : y + 5;
    if (name.contains("_selected_")) {
      lit(g, x + 1, top, width - 2, 26, 6, 1.0F);
    } else {
      Glass.pane(g, x + 1, top, width - 2, 26, 6, tint());
    }
    return true;
  }

  private static boolean effect(
      GuiGraphicsExtractor g, String name, int x, int y, int width, int height, float shown) {
    if (!name.equals("hud/effect_background") && !name.equals("hud/effect_background_ambient")) {
      return false;
    }
    Glass.fadingPane(g, x, y, width, height, 6, tint(), shown);
    return true;
  }

  private static void lit(
      GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, float shown) {
    Glass.fadingPane(g, x, y, width, height, radius, tint(), shown);
    Glass.flat(g, x, y, width, height, radius, faded(0x38FFFFFF, shown));
    Glass.ring(g, x, y, width, height, radius, faded(EDGE, shown));
  }

  private static void knob(
      GuiGraphicsExtractor g, int x, int y, int width, int height, int colour, float shown) {
    Glass.flat(g, x, y, width, height, 3, faded(colour, shown));
    Glass.ring(g, x, y, width, height, 3, faded(EDGE, shown));
  }

  /** Labels made for a light grey panel, in a colour that reads on glass. */
  public static int textColour(int colour) {
    if ((colour != LABEL && colour != TIMER && colour != TOAST_TITLE && colour != BLACK)
        || !Features.GLASS_MENUS.on()) {
      return colour;
    }
    boolean label = colour == LABEL || colour == TIMER;
    if (toasts && !label) {
      return !Features.GLASS_MENUS.popups.get()
          ? colour
          : colour == TOAST_TITLE ? 0xFFE6C2FF : 0xFFE4E9EE;
    }
    boolean inside =
        label
            && Features.GLASS_MENUS.inventories.get()
            && Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?>;
    return !inside ? colour : colour == TIMER ? 0xFFC9D0D8 : 0xFFE9EDF2;
  }
}
