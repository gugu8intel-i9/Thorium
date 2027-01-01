package dev.thorium.client;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** What to draw in place of each of Minecraft's interface pictures, by its name. */
final class GlassLooks {
  private static final int EDGE = 0xB0FFFFFF;
  private static final int WELL = 0x50000000;
  private static final int LIT = 0x38FFFFFF;
  private static final int HOVER = 0x50FFFFFF;
  private static final int BOX = 0x80101418;
  private static final int BOX_OFF = 0x38101418;
  private static final int CARD = 0x30FFFFFF;
  private static final int CARD_RED = 0x60A02828;
  private static final int CHOICE = 0x28FFFFFF;
  private static final int CHOSEN = 0x58FFFFFF;
  private static final int WHITE = 0xFFFFFFFF;
  private static final int KNOB = 0x60FFFFFF;
  private static final int KNOB_LIT = 0x90FFFFFF;
  private static final int TRACK = 0x40000000;
  private static final int TOOLTIP = 0xA0101418;
  private static final int BIG = 7;
  private static final int MEDIUM = 6;
  private static final int SMALL = 5;
  private static final int SLOT = 4;
  private static final int THIN = 3;
  private static final int POPUP = 10;

  /** The empty margin around what shows of a tooltip's picture. */
  private static final int TOOLTIP_MARGIN = 9;

  private static final int TAB_HEIGHT = 26;
  private static final Map<String, Consumer<Spot>> LOOKS = new HashMap<>();

  static {
    widgets();
    checkboxes();
    popups();
    slots();
    choices();
    scrollers();
    recipeBook();
    tabs();
  }

  private static final class Icons {
    static final ItemStack BOOK = new ItemStack(Items.KNOWLEDGE_BOOK);
  }

  /** Where one picture goes, and how much of it has faded in. */
  record Spot(GuiGraphicsExtractor g, Box box, float shown) {
    private static int tint() {
      return Features.GLASS_MENUS.tint.get();
    }

    private int faded(int colour) {
      return Math.round((colour >>> 24) * this.shown) << 24 | (colour & 0xFFFFFF);
    }

    private Spot in(Box part) {
      return new Spot(this.g, part, this.shown);
    }

    private Spot shrink(int across, int down) {
      return this.in(this.box.grow(-across, -down));
    }

    private void pane(int radius) {
      this.pane(radius, tint());
    }

    private void pane(int radius, int tint) {
      Glass.fadingPane(this.g, this.box, new Glass.Tint(radius, tint), this.shown);
    }

    private void card(int radius, int colour) {
      Glass.card(this.g, this.box, radius, this.faded(colour));
    }

    private void flat(int radius, int colour) {
      Glass.flat(this.g, this.box, radius, this.faded(colour));
    }

    private void edged(int radius, int colour) {
      this.flat(radius, colour);
      Glass.ring(this.g, this.box, radius, this.faded(EDGE));
    }

    private void lit(int radius) {
      this.pane(radius);
      this.edged(radius, LIT);
    }

    private void book() {
      this.g.item(Icons.BOOK, this.box.x() + 2, this.box.y() + 1);
    }

    /** The creative inventory's tabs are 32 high, with part of it under the panel. */
    private Spot tab(int top) {
      Box whole = this.box;
      return this.in(new Box(whole.x() + 1, whole.y() + top, whole.width() - 2, TAB_HEIGHT));
    }
  }

  private GlassLooks() {}

  @Nullable
  static Consumer<Spot> of(String name) {
    return LOOKS.get(name);
  }

  private static void add(Consumer<Spot> look, String... names) {
    for (String name : names) {
      LOOKS.put(name, look);
    }
  }

  private static void widgets() {
    add(s -> s.pane(BIG), "widget/button", "widget/slider", "widget/tab");
    add(
        s -> s.lit(BIG),
        "widget/button_highlighted",
        "widget/slider_highlighted",
        "widget/tab_highlighted",
        "widget/tab_selected",
        "widget/tab_selected_highlighted");
    add(s -> s.card(BIG, 0x40101418), "widget/button_disabled");
    add(s -> s.shrink(1, 2).edged(THIN, KNOB), "widget/slider_handle");
    add(s -> s.shrink(1, 2).edged(THIN, KNOB_LIT), "widget/slider_handle_highlighted");
    add(s -> s.card(MEDIUM, BOX), "widget/text_field");
    add(
        s -> {
          s.card(MEDIUM, BOX);
          Glass.ring(s.g, s.box, MEDIUM, s.faded(EDGE));
        },
        "widget/text_field_highlighted");
  }

  private static void checkboxes() {
    add(s -> s.pane(SMALL), "widget/checkbox");
    add(s -> s.lit(SMALL), "widget/checkbox_highlighted");
    add(
        s -> {
          s.lit(SMALL);
          s.shrink(4, 4).flat(THIN, WHITE);
        },
        "widget/checkbox_selected",
        "widget/checkbox_selected_highlighted");
    add(s -> s.shrink(1, 0).flat(THIN, KNOB_LIT), "widget/scroller");
    add(s -> s.shrink(1, 0).flat(THIN, TRACK), "widget/scroller_background");
  }

  private static void popups() {
    add(
        s -> s.shrink(2, 2).pane(BIG),
        "toast/advancement",
        "toast/recipe",
        "toast/system",
        "toast/tutorial",
        "toast/now_playing");
    add(s -> s.shrink(TOOLTIP_MARGIN, TOOLTIP_MARGIN).pane(SMALL, TOOLTIP), "tooltip/background");
    add(s -> {}, "tooltip/frame");
    add(s -> Glass.thickPane(s.g, s.box, POPUP, Spot.tint()), "popup/background");
    add(
        s -> s.pane(MEDIUM),
        "hud/effect_background",
        "hud/effect_background_ambient",
        "container/inventory/effect_background",
        "container/inventory/effect_background_ambient");
  }

  private static void slots() {
    add(s -> s.card(SLOT, WELL), "container/slot", "container/beacon/button_disabled");
    add(s -> s.shrink(THIN, THIN).edged(SLOT, HOVER), "container/slot_highlight_back");
    add(s -> {}, "container/slot_highlight_front");
    add(s -> s.card(SLOT, BOX), "container/anvil/text_field");
    add(
        s -> s.card(SLOT, BOX_OFF),
        "container/anvil/text_field_disabled",
        "container/enchanting_table/enchantment_slot_disabled");
  }

  private static void choices() {
    String[] names = {
      "container/stonecutter/recipe", "container/loom/pattern", "container/beacon/button"
    };
    for (String name : names) {
      add(s -> s.card(SLOT, CHOICE), name);
      add(s -> s.card(SLOT, CHOSEN), name + "_highlighted");
      add(s -> s.edged(SLOT, CHOSEN), name + "_selected");
    }
  }

  private static void scrollers() {
    String[] places = {"creative_inventory", "stonecutter", "loom", "villager"};
    for (String place : places) {
      String name = "container/" + place + "/scroller";
      add(s -> s.shrink(1, 0).flat(SLOT, 0xA0FFFFFF), name);
      add(s -> s.shrink(1, 0).flat(SLOT, 0x40FFFFFF), name + "_disabled");
    }
  }

  private static void recipeBook() {
    add(s -> s.pane(MEDIUM), "recipe_book/overlay_recipe", "recipe_book/tab");
    add(s -> s.lit(MEDIUM), "recipe_book/tab_selected");
    add(
        s -> {
          s.card(SMALL, CARD);
          s.book();
        },
        "recipe_book/button");
    add(
        s -> {
          s.lit(SMALL);
          s.book();
        },
        "recipe_book/button_highlighted");
    add(s -> s.card(SMALL, CARD), "recipe_book/slot_craftable", "recipe_book/slot_many_craftable");
    add(
        s -> s.card(SMALL, CARD_RED),
        "recipe_book/slot_uncraftable",
        "recipe_book/slot_many_uncraftable");
  }

  private static void tabs() {
    for (int i = 1; i <= 7; i++) {
      String top = "container/creative_inventory/tab_top_";
      String bottom = "container/creative_inventory/tab_bottom_";
      add(s -> s.tab(1).lit(MEDIUM), top + "selected_" + i);
      add(s -> s.tab(1).pane(MEDIUM), top + "unselected_" + i);
      add(s -> s.tab(5).lit(MEDIUM), bottom + "selected_" + i);
      add(s -> s.tab(5).pane(MEDIUM), bottom + "unselected_" + i);
    }
  }
}
