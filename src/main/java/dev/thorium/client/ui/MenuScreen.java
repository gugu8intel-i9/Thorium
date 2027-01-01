package dev.thorium.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.thorium.client.Box;
import dev.thorium.client.Feature;
import dev.thorium.client.Glass;
import dev.thorium.client.Profiles;
import dev.thorium.client.ThoriumClient;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.config.ThoriumOptionsScreen;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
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

  private enum Tab {
    ALL("All"),
    HUD("HUD"),
    GAME("Game"),
    LOOKS("Looks"),
    CHAT("Chat"),
    SPEED("Speed"),
    PROFILES("Profiles"),
    COLOURS("Colours");

    private final String title;

    Tab(String title) {
      this.title = title;
    }

    private boolean shows(Feature feature) {
      return this == ALL || this.name().equals(feature.category.name());
    }

    private boolean listsFeatures() {
      return this != SPEED && this != PROFILES && this != COLOURS;
    }
  }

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
    Glass.thickPane(pen.g(), this.panel, EDGE, Paint.panel());
    this.sidebar(pen);
    int x = this.panel.x() + SIDE + PAD + 2;
    int inner = panelWidth - SIDE - 2 * PAD - 8;
    this.header(pen, new Box(x, this.panel.y() + 9, inner, EDGE));
    Box list = new Box(x, this.panel.y() + TOP, inner, panelHeight - TOP - 10);
    this.scroll = Math.clamp(this.scroll, 0.0, Math.max(0, this.contentHeight - list.height()));
    this.clip(pen, new Box(x, list.y(), inner + PAD, list.height()));
    Box content = list.move(0, -(int) this.scroll);
    this.contentHeight = this.content(pen, content) - content.y();
    this.unclip(pen);
    this.scrollBar(pen, new Box(list.right() + 3, list.y(), 2, list.height()));
  }

  private void sidebar(Pen pen) {
    int x = this.panel.x();
    int line = x + SIDE;
    pen.g().fill(line, this.panel.y() + 12, line + 1, this.panel.bottom() - 12, Paint.track());
    pen.text("Thorium", x + 12, this.panel.y() + 11, Paint.text());
    Box row = new Box(x + 4, this.panel.y() + TOP, SIDE - 8, TAB_HEIGHT);
    for (Tab each : Tab.values()) {
      boolean current = each == tab;
      if (current || this.over(pen, row)) {
        Box back = new Box(row.x() + 2, row.y(), row.width() - 4, TAB_HEIGHT - 1);
        Glass.card(pen.g(), back, 8, current ? Paint.accent() : Paint.cardHover());
      }
      pen.text(each.title, x + 14, row.y() + 4, current ? Paint.WHITE : Paint.text());
      this.click(row, () -> this.go(each, null));
      row = row.move(0, TAB_HEIGHT);
    }
    this.button(
        pen,
        new Box(x + 8, this.panel.bottom() - 26, SIDE - 16, 18),
        new Button("Move HUD", false, this::moveHud));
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
    this.scroll = 0.0;
  }

  private void open(Feature feature) {
    this.opened = feature;
    this.scroll = 0.0;
  }

  private void header(Pen pen, Box area) {
    Feature feature = this.opened;
    if (feature != null) {
      Box back = new Box(area.x(), area.y(), 44, area.height());
      this.button(pen, back, new Button("< Back", false, () -> this.go(tab, null)));
      pen.text(feature.name, area.x() + 52, area.y() + 4, Paint.text());
      pen.toggle(area.right() - 28, area.y() + 3, feature.on());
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
      default -> this.pages.cards(pen, area, this.found(), this::open);
    };
  }

  private void allSpeedSettings() {
    this.minecraft.gui.setScreen(new ThoriumOptionsScreen(this, this.minecraft.options));
  }

  private List<Feature> found() {
    if (this.typed.isEmpty()) {
      return ThoriumClient.features().stream().filter(tab::shows).toList();
    }
    String wanted = this.typed.toLowerCase(Locale.ROOT);
    return ThoriumClient.features().stream()
        .filter(f -> has(f.name, wanted) || has(f.about, wanted))
        .sorted(Comparator.comparing(f -> !has(f.name, wanted)))
        .toList();
  }

  private static boolean has(String text, String wanted) {
    return text.toLowerCase(Locale.ROOT).contains(wanted);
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
    this.minecraft.gui.setScreen(this.parent);
  }

  @Override
  public void removed() {
    Profiles.save();
    ThoriumConfig.save();
  }
}
