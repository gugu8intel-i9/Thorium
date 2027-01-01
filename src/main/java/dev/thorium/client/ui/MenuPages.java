package dev.thorium.client.ui;

import dev.thorium.client.Box;
import dev.thorium.client.Feature;
import dev.thorium.client.Glass;
import dev.thorium.client.Lettering;
import dev.thorium.client.Profiles;
import dev.thorium.client.hud.HudItem;
import dev.thorium.client.ui.PageScreen.Button;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;

/**
 * What the menu shows under each heading. Every page is drawn from the top of an area and returns
 * the height where it ended.
 */
final class MenuPages {
  private static final int CARD = 40;
  private static final int CARD_GAP = 4;
  private static final int TWO_COLUMNS = 260;
  private static final int LINE = 9;
  private static final int ROW = 22;
  private static final int ROW_STEP = 25;
  private static final int BUTTON = 16;
  private static final int BELOW = 20;
  private static final int COLOURS = 48;
  private static final int SWATCH = 18;
  private static final int SWATCH_STEP = 24;
  private final PageScreen screen;
  private final SettingRows rows;

  MenuPages(PageScreen screen) {
    this.screen = screen;
    this.rows = new SettingRows(screen);
  }

  int cards(Pen pen, Box area, List<Feature> found, Consumer<Feature> open) {
    if (found.isEmpty()) {
      pen.text("Nothing found", area.x() + 6, area.y() + 6, Paint.faint());
      return area.y() + CARD;
    }
    int columns = area.width() >= TWO_COLUMNS ? 2 : 1;
    int width = (area.width() - (columns - 1) * CARD_GAP) / columns;
    Box first = new Box(area.x(), area.y(), width, CARD);
    for (int i = 0; i < found.size(); i++) {
      Box box = first.move(i % columns * (width + CARD_GAP), i / columns * (CARD + CARD_GAP));
      this.card(pen, box, found.get(i), open);
    }
    return area.y() + (found.size() + columns - 1) / columns * (CARD + CARD_GAP);
  }

  private void card(Pen pen, Box box, Feature feature, Consumer<Feature> open) {
    pen.card(feature, box, this.screen.over(pen, box));
    pen.text(feature.name, box.x() + 9, box.y() + 6, Paint.text());
    pen.toggle(feature, new Box(box.right() - 30, box.y() + 6, 0, 0), feature.on());
    Font font = this.screen.getFont();
    List<FormattedCharSequence> lines = font.split(Lettering.of(feature.about), box.width() - 16);
    for (int i = 0; i < Math.min(2, lines.size()); i++) {
      int y = box.y() + 18 + i * LINE;
      pen.g().text(font, lines.get(i), box.x() + 9, y, Glass.faded(Paint.faint()), false);
    }
    this.screen.click(box, () -> open.accept(feature));
    this.screen.click(new Box(box.right() - 34, box.y(), 34, 17), () -> feature.set(!feature.on()));
  }

  int details(Pen pen, Box area, Feature feature, Runnable moveHud) {
    String about = Pen.fit(feature.about, area.width());
    pen.text(about, area.x(), area.y() + 2, Paint.faint());
    int end = this.rows.draw(pen, feature.settings(), area.move(0, 15));
    Box reset = new Box(area.x(), end + 2, 60, BUTTON);
    this.screen.button(pen, reset, new Button("Reset", false, feature::reset));
    if (feature instanceof HudItem) {
      this.screen.button(
          pen,
          new Box(area.x() + 66, end + 2, 100, BUTTON),
          new Button("Move and resize", false, moveHud));
    }
    return end + BELOW;
  }

  int speed(Pen pen, Box area, Runnable openAll) {
    int end = this.rows.draw(pen, SpeedSettings.ALL, area);
    this.screen.button(
        pen,
        new Box(area.x(), end + 2, 120, BUTTON),
        new Button("All speed settings", false, openAll));
    return end + BELOW;
  }

  int profiles(Pen pen, Box area) {
    Box row = new Box(area.x(), area.y(), area.width(), ROW);
    for (String name : Profiles.names()) {
      pen.row(row, name);
      if (name.equals(Profiles.current())) {
        String used = "In use";
        int x = row.right() - 7 - Lettering.width(used);
        pen.text(used, x, row.y() + 7, Paint.accent());
      } else {
        this.screen.button(
            pen,
            new Box(row.right() - 100, row.y() + 3, 44, BUTTON),
            new Button("Use", true, () -> Profiles.use(name)));
        this.screen.button(
            pen,
            new Box(row.right() - 52, row.y() + 3, 48, BUTTON),
            new Button("Delete", false, () -> Profiles.delete(name)));
      }
      row = row.move(0, ROW_STEP);
    }
    return row.y();
  }

  int colours(Pen pen, Box area) {
    Box row = new Box(area.x(), area.y(), area.width(), ROW);
    pen.row(row, "Light menu");
    pen.toggle("light", new Box(row.right() - 28, row.y() + 6, 0, 0), Profiles.light());
    this.screen.click(row, () -> Profiles.setTheme(Profiles.accent(), !Profiles.light()));
    row = row.move(0, ROW_STEP);
    pen.row(row, "Blur behind glass");
    pen.toggle("blur", new Box(row.right() - 28, row.y() + 6, 0, 0), Profiles.blur());
    this.screen.click(row, () -> Profiles.setBlur(!Profiles.blur()));
    row = row.move(0, ROW_STEP);
    pen.row(new Box(row.x(), row.y(), row.width(), COLOURS), "Main colour");
    for (int i = 0; i < Paint.ACCENTS.length; i++) {
      int accent = i;
      Box swatch = new Box(row.x() + 7 + i * SWATCH_STEP, row.y() + 22, SWATCH, SWATCH);
      if (i == Profiles.accent()) {
        Glass.ring(pen.g(), swatch.grow(2), SWATCH / 2 + 2, Paint.text());
      }
      Glass.card(pen.g(), swatch, SWATCH / 2, Paint.ACCENTS[i]);
      this.screen.click(swatch.grow(2), () -> Profiles.setTheme(accent, Profiles.light()));
    }
    return row.y() + COLOURS + 3;
  }
}
