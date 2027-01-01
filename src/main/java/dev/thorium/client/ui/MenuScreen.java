package dev.thorium.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.thorium.client.Feature;
import dev.thorium.client.Glass;
import dev.thorium.client.Lettering;
import dev.thorium.client.Profiles;
import dev.thorium.client.ThoriumClient;
import dev.thorium.client.hud.HudItem;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.config.ThoriumOptionsScreen;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/** The Thorium menu: every feature, its settings, speed settings, profiles and colours. */
public final class MenuScreen extends PageScreen {
  private static final int SIDE = 84;
  private static final int PAD = 6;
  private static final int CARD = 40;
  private static final int GAP = 4;
  private static final int TAB_HEIGHT = 17;
  private static final int TOP = 30;
  private static final int TYPED_MAX = 24;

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
  private final SettingRows rows = new SettingRows(this);
  @Nullable private Feature opened;
  private String typed = "";
  private double scroll;
  private int contentHeight;
  private int left;
  private int top;
  private int panelWidth;
  private int panelHeight;

  public MenuScreen(@Nullable Screen parent) {
    super(Component.translatable("thorium.menu.title"));
    this.parent = parent;
  }

  /** Straight to one feature's settings. */
  MenuScreen(@Nullable Screen parent, Feature feature) {
    this(parent);
    this.opened = feature;
  }

  @Override
  void page(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    this.panelWidth = Math.min(this.width - 16, 452);
    this.panelHeight = Math.min(this.height - 16, 260);
    this.left = (this.width - this.panelWidth) / 2;
    this.top = (this.height - this.panelHeight) / 2;
    Glass.thickPane(g, this.left, this.top, this.panelWidth, this.panelHeight, 16, Paint.panel());
    this.sidebar(g, mouseX, mouseY);
    int x = this.left + SIDE + PAD + 2;
    int width = this.panelWidth - SIDE - 2 * PAD - 8;
    this.header(g, mouseX, mouseY, x, width);
    int listTop = this.top + TOP;
    int listBottom = this.top + this.panelHeight - 10;
    this.scroll =
        Math.clamp(this.scroll, 0.0, Math.max(0, this.contentHeight - (listBottom - listTop)));
    this.clip(g, x, listTop, x + width + 6, listBottom);
    int y = listTop - (int) this.scroll;
    int end = this.content(g, mouseX, mouseY, x, y, width);
    this.contentHeight = end - y;
    this.unclip(g);
    this.scrollBar(g, x + width + 3, listTop, listBottom - listTop);
  }

  private void sidebar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    g.fill(
        this.left + SIDE,
        this.top + 12,
        this.left + SIDE + 1,
        this.top + this.panelHeight - 12,
        Paint.track());
    Paint.text(g, this.font, "Thorium", this.left + 12, this.top + 11, Paint.text());
    int y = this.top + TOP;
    for (Tab each : Tab.values()) {
      boolean current = each == tab;
      if (current || this.over(mouseX, mouseY, this.left + 4, y, SIDE - 8, TAB_HEIGHT - 1)) {
        Glass.card(
            g,
            this.left + 6,
            y,
            SIDE - 12,
            TAB_HEIGHT - 1,
            8,
            current ? Paint.accent() : Paint.cardHover());
      }
      Paint.text(
          g, this.font, each.title, this.left + 14, y + 4, current ? 0xFFFFFFFF : Paint.text());
      this.click(this.left + 4, y, SIDE - 8, TAB_HEIGHT, () -> this.go(each, null));
      y += TAB_HEIGHT;
    }
    this.button(
        g,
        mouseX,
        mouseY,
        "Move HUD",
        this.left + 8,
        this.top + this.panelHeight - 26,
        SIDE - 16,
        18,
        false,
        () -> this.minecraft.gui.setScreen(new HudEditorScreen(this)));
  }

  private void go(Tab next, @Nullable Feature feature) {
    tab = next;
    this.opened = feature;
    this.typed = "";
    this.scroll = 0.0;
  }

  private void header(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int width) {
    int y = this.top + 9;
    Feature feature = this.opened;
    if (feature != null) {
      this.button(g, mouseX, mouseY, "< Back", x, y, 44, 16, false, () -> this.go(tab, null));
      Paint.text(g, this.font, feature.name, x + 52, y + 4, Paint.text());
      SettingRows.toggle(g, x + width - 28, y + 3, feature.on());
      this.click(x + width - 34, y, 34, 16, () -> feature.set(!feature.on()));
      return;
    }
    if (tab.listsFeatures() || tab == Tab.PROFILES) {
      boolean search = tab != Tab.PROFILES;
      int room = search ? width : width - 64;
      Glass.card(g, x, y, room, 16, 8, Paint.card());
      String hint = search ? "Type to search" : "Type a name for a new profile";
      String shown =
          this.typed.isEmpty()
              ? hint
              : this.typed + (System.currentTimeMillis() / 500L % 2L == 0L ? "_" : "");
      Paint.text(
          g,
          this.font,
          Paint.fit(this.font, shown, room - 18),
          x + 9,
          y + 4,
          this.typed.isEmpty() ? Paint.faint() : Paint.text());
      if (!search) {
        this.button(
            g, mouseX, mouseY, "Create", x + room + 4, y, 60, 16, true, this::createProfile);
      }
    } else {
      Paint.text(g, this.font, tab.title, x, y + 4, Paint.text());
    }
  }

  private void createProfile() {
    if (Profiles.create(this.typed)) {
      this.typed = "";
    }
  }

  private int content(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int width) {
    if (this.opened != null) {
      return this.details(g, mouseX, mouseY, this.opened, x, y, width);
    }
    return switch (tab) {
      case SPEED -> this.speed(g, mouseX, mouseY, x, y, width);
      case PROFILES -> this.profiles(g, mouseX, mouseY, x, y, width);
      case COLOURS -> this.colours(g, x, y, width);
      default -> this.cards(g, mouseX, mouseY, x, y, width);
    };
  }

  private int cards(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int width) {
    String wanted = this.typed.toLowerCase(Locale.ROOT);
    List<Feature> found =
        ThoriumClient.features().stream()
            .filter(f ->
                wanted.isEmpty()
                    ? tab.shows(f)
                    : (f.name + " " + f.about).toLowerCase(Locale.ROOT).contains(wanted))
            .sorted(Comparator.comparing(f -> !f.name.toLowerCase(Locale.ROOT).contains(wanted)))
            .toList();
    if (found.isEmpty()) {
      Paint.text(g, this.font, "Nothing found", x + PAD, y + PAD, Paint.faint());
      return y + CARD;
    }
    int columns = width >= 260 ? 2 : 1;
    int cardWidth = (width - (columns - 1) * GAP) / columns;
    for (int i = 0; i < found.size(); i++) {
      this.card(
          g,
          mouseX,
          mouseY,
          found.get(i),
          x + i % columns * (cardWidth + GAP),
          y + i / columns * (CARD + GAP),
          cardWidth);
    }
    return y + (found.size() + columns - 1) / columns * (CARD + GAP);
  }

  private void card(
      GuiGraphicsExtractor g, int mouseX, int mouseY, Feature feature, int x, int y, int width) {
    boolean hover = this.over(mouseX, mouseY, x, y, width, CARD);
    Paint.card(g, x, y, width, CARD, hover);
    Paint.text(g, this.font, feature.name, x + 9, y + 6, Paint.text());
    SettingRows.toggle(g, x + width - 30, y + 6, feature.on());
    int lineY = y + 18;
    List<FormattedCharSequence> lines = this.font.split(Lettering.of(feature.about), width - 16);
    for (FormattedCharSequence line : lines.subList(0, Math.min(2, lines.size()))) {
      g.text(this.font, line, x + 9, lineY, Paint.faint(), false);
      lineY += 9;
    }
    this.click(
        x,
        y,
        width,
        CARD,
        () -> {
          this.opened = feature;
          this.scroll = 0.0;
        });
    this.click(x + width - 34, y, 34, 17, () -> feature.set(!feature.on()));
  }

  private int details(
      GuiGraphicsExtractor g, int mouseX, int mouseY, Feature feature, int x, int y, int width) {
    Paint.text(g, this.font, Paint.fit(this.font, feature.about, width), x, y + 2, Paint.faint());
    int end = this.rows.draw(g, this.font, feature.settings(), x, y + 15, width, mouseX, mouseY);
    this.button(g, mouseX, mouseY, "Reset", x, end + 2, 60, 16, false, feature::reset);
    if (feature instanceof HudItem) {
      this.button(
          g,
          mouseX,
          mouseY,
          "Move and resize",
          x + 66,
          end + 2,
          100,
          16,
          false,
          () -> this.minecraft.gui.setScreen(new HudEditorScreen(this)));
    }
    return end + 20;
  }

  private int speed(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int width) {
    int end = this.rows.draw(g, this.font, SpeedSettings.ALL, x, y, width, mouseX, mouseY);
    this.button(
        g,
        mouseX,
        mouseY,
        "All speed settings",
        x,
        end + 2,
        120,
        16,
        false,
        () -> this.minecraft.gui.setScreen(new ThoriumOptionsScreen(this, this.minecraft.options)));
    return end + 20;
  }

  private int profiles(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int width) {
    for (String name : Profiles.names()) {
      boolean current = name.equals(Profiles.current());
      Paint.card(g, x, y, width, 22, false);
      Paint.text(g, this.font, name, x + 7, y + 7, Paint.text());
      if (current) {
        Paint.text(
            g,
            this.font,
            "In use",
            x + width - 7 - Lettering.width(this.font, "In use"),
            y + 7,
            Paint.accent());
      } else {
        this.button(
            g,
            mouseX,
            mouseY,
            "Use",
            x + width - 100,
            y + 3,
            44,
            16,
            true,
            () -> Profiles.use(name));
        this.button(
            g,
            mouseX,
            mouseY,
            "Delete",
            x + width - 52,
            y + 3,
            48,
            16,
            false,
            () -> Profiles.delete(name));
      }
      y += 25;
    }
    return y;
  }

  private int colours(GuiGraphicsExtractor g, int x, int y, int width) {
    Paint.card(g, x, y, width, 22, false);
    Paint.text(g, this.font, "Light menu", x + 7, y + 7, Paint.text());
    SettingRows.toggle(g, x + width - 28, y + 6, Profiles.light());
    this.click(x, y, width, 22, () -> Profiles.setTheme(Profiles.accent(), !Profiles.light()));
    y += 25;
    Paint.card(g, x, y, width, 22, false);
    Paint.text(g, this.font, "Blur behind glass", x + 7, y + 7, Paint.text());
    SettingRows.toggle(g, x + width - 28, y + 6, Profiles.blur());
    this.click(x, y, width, 22, () -> Profiles.setBlur(!Profiles.blur()));
    y += 25;
    Paint.card(g, x, y, width, 48, false);
    Paint.text(g, this.font, "Main colour", x + 7, y + 6, Paint.text());
    for (int i = 0; i < Paint.ACCENTS.length; i++) {
      int accent = i;
      int at = x + 7 + i * 24;
      if (i == Profiles.accent()) {
        Glass.ring(g, at - 2, y + 20, 22, 22, 11, Paint.text());
      }
      Glass.card(g, at, y + 22, 18, 18, 9, Paint.ACCENTS[i]);
      this.click(at - 2, y + 20, 22, 22, () -> Profiles.setTheme(accent, Profiles.light()));
    }
    return y + 51;
  }

  private void scrollBar(GuiGraphicsExtractor g, int x, int y, int height) {
    if (this.contentHeight > height) {
      int size = Math.max(12, height * height / this.contentHeight);
      int at = (int) (this.scroll * (height - size) / (this.contentHeight - height));
      Glass.flat(g, x, y + at, 2, size, 1, Paint.track());
      this.zone(
          x - 2,
          y,
          6,
          height,
          true,
          (mx, my) ->
              this.scroll =
                  (my - y - size / 2.0) * (this.contentHeight - height) / (height - size));
    }
  }

  @Override
  public boolean mouseScrolled(double x, double y, double dx, double dy) {
    this.scroll -= dy * 24.0;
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
