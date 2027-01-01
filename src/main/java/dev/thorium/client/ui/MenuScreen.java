package dev.thorium.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.thorium.client.Box;
import dev.thorium.client.Feature;
import dev.thorium.client.Glass;
import dev.thorium.client.Profiles;
import dev.thorium.client.ThoriumClient;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.config.ThoriumOptionsScreen;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** The Thorium menu: every feature, its settings, speed settings, profiles and colours. */
public final class MenuScreen extends PageScreen {
  private static final int SIDE = 84;
  private static final int PAD = 6;
  private static final int TAB_HEIGHT = 17;
  private static final int TOP = 30;
  private static final int TYPED_MAX = 24;
  private static final int EDGE = 16;
  private static final int WIDEST = 452;
  private static final int TALLEST = 260;
  private static final int SMALLEST_BAR = 12;
  private static final double SCROLL_STEP = 24.0;
  private static final long BLINK_MS = 500L;

  /** Names of the numbers that glide. */
  private static final String PAGE = "page";

  private static final String SCROLL = "scroll";

  /** How far a new page slides in. */
  private static final float SLIDE = 14.0F;

  private static final List<Tab> TABS = List.of(Tab.values());
  private static Tab tab = Tab.ALL;
  @Nullable private final Screen parent;
  private final MenuPages pages = new MenuPages(this);
  @Nullable private Feature opened;
  private String typed = "";
  private double scroll;
  private int contentHeight;
  private Box panel = new Box(0, 0, 0, 0);

  /** Shows the menu; closing it goes back to {@code parent}, or to the game if that is null. */
  public static void show(@Nullable Screen parent) {
    Minecraft.getInstance().gui.setScreen(new MenuScreen(parent));
  }

  private MenuScreen(@Nullable Screen parent) {
    super(Component.translatable("thorium.menu.title"));
    this.parent = parent;
  }

  /** Straight to one feature's settings. */
  MenuScreen(@Nullable Screen parent, Feature feature) {
    this(parent);
    this.opened = feature;
  }

  @Override
  void page(Pen pen) {
    int panelWidth = Math.min(this.width - EDGE, WIDEST);
    int panelHeight = Math.min(this.height - EDGE, TALLEST);
    this.panel =
        new Box(
            (this.width - panelWidth) / 2,
            (this.height - panelHeight) / 2,
            panelWidth,
            panelHeight);
    this.popping(pen, () -> this.panel(pen));
  }

  private void panel(Pen pen) {
    Glass.thickPane(pen.g(), this.panel, EDGE, Paint.panel());
    this.sidebar(pen);
    int x = this.panel.x() + SIDE + PAD + 2;
    int inner = this.panel.width() - SIDE - 2 * PAD - 8;
    this.header(pen, new Box(x, this.panel.y() + 9, inner, EDGE));
    Box list = new Box(x, this.panel.y() + TOP, inner, this.panel.height() - TOP - 10);
    this.scroll = Math.clamp(this.scroll, 0.0, Math.max(0, this.contentHeight - list.height()));
    this.clip(pen, new Box(x, list.y(), inner + PAD, list.height()));
    float scrolled = pen.motion().to(SCROLL, (float) this.scroll);
    int whole = (int) scrolled;
    Box content = list.move(0, -whole);
    float there = pen.motion().to(PAGE, true);
    pen.shifted(
        0.0F,
        whole - scrolled + (1.0F - there) * SLIDE,
        () ->
            Glass.faded(
                there, () -> this.contentHeight = this.content(pen, content) - content.y()));
    this.unclip(pen);
    this.scrollBar(pen, new Box(list.right() + 3, list.y(), 2, list.height()));
  }

  private void sidebar(Pen pen) {
    int x = this.panel.x();
    int line = x + SIDE;
    int down = this.panel.y() + 12;
    pen.g().fill(line, down, line + 1, this.panel.bottom() - 12, Glass.faded(Paint.track()));
    pen.text("Thorium", x + 12, this.panel.y() + 11, Paint.text());
    this.tabs(pen, new Box(x + 4, this.panel.y() + TOP, SIDE - 8, TAB_HEIGHT));
    this.button(
        pen,
        new Box(x + 8, this.panel.bottom() - 26, SIDE - 16, 18),
        new Button("Move HUD", false, this::moveHud));
  }

  private void tabs(Pen pen, Box first) {
    Box pill = new Box(first.x() + 2, first.y(), first.width() - 4, TAB_HEIGHT - 1);
    float chosen = pen.motion().to("tab", TABS.indexOf(tab) * TAB_HEIGHT);
    pen.shifted(0.0F, chosen, () -> Glass.card(pen.g(), pill, 8, Paint.accent()));
    for (int i = 0; i < TABS.size(); i++) {
      Tab each = TABS.get(i);
      Box row = first.move(0, i * TAB_HEIGHT);
      Box back = pill.move(0, i * TAB_HEIGHT);
      boolean current = each == tab;
      float light = pen.motion().to(each, !current && this.over(pen, row));
      Glass.faded(light, () -> Glass.card(pen.g(), back, 8, Paint.cardHover()));
      pen.text(each.title, first.x() + 10, row.y() + 4, current ? Paint.WHITE : Paint.text());
      this.click(row, () -> this.go(each, null));
    }
  }

  private void moveHud() {
    this.minecraft.gui.setScreen(new HudEditorScreen(this));
  }

  private static void remember(Tab next) {
    tab = next;
  }

  private void go(Tab next, @Nullable Feature feature) {
    remember(next);
    this.opened = feature;
    this.typed = "";
    this.turnPage();
  }

  private void open(Feature feature) {
    this.opened = feature;
    this.turnPage();
  }

  /** The new page slides in from the top of its list. */
  private void turnPage() {
    this.scroll = 0.0;
    this.start(SCROLL);
    this.start(PAGE);
  }

  private void header(Pen pen, Box area) {
    Feature feature = this.opened;
    if (feature != null) {
      Box back = new Box(area.x(), area.y(), 44, area.height());
      this.button(pen, back, new Button("< Back", false, () -> this.go(tab, null)));
      pen.text(feature.name, area.x() + 52, area.y() + 4, Paint.text());
      pen.toggle(feature, new Box(area.right() - 28, area.y() + 3, 0, 0), feature.on());
      this.click(
          new Box(area.right() - 34, area.y(), 34, area.height()),
          () -> feature.set(!feature.on()));
    } else if (tab == Tab.PROFILES) {
      Box field = new Box(area.x(), area.y(), area.width() - 64, area.height());
      this.field(pen, field, "Type a name for a new profile");
      this.button(
          pen,
          new Box(field.right() + 4, area.y(), 60, area.height()),
          new Button("Create", true, this::createProfile));
    } else if (tab.listsFeatures()) {
      this.field(pen, area, "Type to search");
    } else {
      pen.text(tab.title, area.x(), area.y() + 4, Paint.text());
    }
  }

  private void field(Pen pen, Box box, String hint) {
    Glass.card(pen.g(), box, 8, Paint.card());
    boolean empty = this.typed.isEmpty();
    boolean blink = System.currentTimeMillis() / BLINK_MS % 2L == 0L;
    String shown = empty ? hint : this.typed + (blink ? "_" : "");
    pen.text(
        Pen.fit(shown, box.width() - 18),
        box.x() + 9,
        box.y() + 4,
        empty ? Paint.faint() : Paint.text());
  }

  private void createProfile() {
    if (Profiles.create(this.typed)) {
      this.typed = "";
    }
  }

  private int content(Pen pen, Box area) {
    if (this.opened != null) {
      return this.pages.details(pen, area, this.opened, this::moveHud);
    }
    return switch (tab) {
      case SPEED -> this.pages.speed(pen, area, this::allSpeedSettings);
      case PROFILES -> this.pages.profiles(pen, area);
      case COLOURS -> this.pages.colours(pen, area);
      default -> this.pages.cards(pen, area, tab.find(this.typed), this::open);
    };
  }

  private void allSpeedSettings() {
    this.minecraft.gui.setScreen(new ThoriumOptionsScreen(this, this.minecraft.options));
  }

  private void scrollBar(Pen pen, Box track) {
    int hidden = this.contentHeight - track.height();
    if (hidden <= 0) {
      return;
    }
    int size = Math.max(SMALLEST_BAR, track.height() * track.height() / this.contentHeight);
    int room = track.height() - size;
    int at = (int) (this.scroll * room / hidden);
    Glass.flat(pen.g(), new Box(track.x(), track.y() + at, track.width(), size), 1, Paint.track());
    this.drag(
        track.grow(2, 0), (x, y) -> this.scroll = (y - track.y() - size / 2.0) * hidden / room);
  }

  @Override
  public boolean mouseScrolled(double x, double y, double dx, double dy) {
    this.scroll -= dy * SCROLL_STEP;
    return true;
  }

  @Override
  public boolean charTyped(CharacterEvent event) {
    if (this.opened == null
        && (tab.listsFeatures() || tab == Tab.PROFILES)
        && this.typed.length() < TYPED_MAX
        && event.isAllowedChatCharacter()) {
      this.typed += event.codepointAsString();
      this.scroll = 0.0;
      return true;
    }
    return false;
  }

  @Override
  public boolean keyPressed(KeyEvent event) {
    if (event.key() == InputConstants.KEY_BACKSPACE && !this.typed.isEmpty()) {
      this.typed = this.typed.substring(0, this.typed.offsetByCodePoints(this.typed.length(), -1));
      return true;
    }
    if (event.key() == InputConstants.KEY_RETURN && tab == Tab.PROFILES && this.opened == null) {
      this.createProfile();
      return true;
    }
    if (event.isEscape() && (this.opened != null || !this.typed.isEmpty())) {
      this.go(tab, null);
      return true;
    }
    if (this.typed.isEmpty() && ThoriumClient.isMenuKey(event)) {
      this.onClose();
      return true;
    }
    return super.keyPressed(event);
  }

  @Override
  public void onClose() {
    if (this.parent == null) {
      this.fadeAway();
    } else {
      this.minecraft.gui.setScreen(this.parent);
    }
  }

  @Override
  public void removed() {
    Profiles.save();
    ThoriumConfig.save();
  }
}
