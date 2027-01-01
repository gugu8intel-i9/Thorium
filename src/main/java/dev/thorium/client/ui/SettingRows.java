package dev.thorium.client.ui;

import dev.thorium.client.Box;
import dev.thorium.client.Glass;
import dev.thorium.client.Lettering;
import dev.thorium.client.Setting;
import java.awt.Color;
import java.util.List;
import java.util.function.DoubleConsumer;
import org.jspecify.annotations.Nullable;

/** Draws a list of settings, one row each, with the control that fits each kind. */
final class SettingRows {
  private static final int ROW = 20;
  private static final int GAP = 3;
  private static final int SIDE = 6;
  private static final int CONTROL = 120;
  private static final int NUMBER = 44;
  private static final int BAR = 14;
  private static final int BAR_NAME = 70;
  private static final int KNOB = 10;
  private static final int KNOB_EDGE = 0x30000000;
  private static final int GREY = 0xFF808080;
  private static final int OPAQUE = 0xFF000000;
  private static final float MOST = 255.0F;
  private static final int HUE = 0;
  private static final int STRENGTH = 1;
  private static final int BRIGHTNESS = 2;
  private static final int OPACITY = 3;
  private static final String[] COLOUR_BARS = {"Hue", "Strength", "Brightness", "Opacity"};
  private final PageScreen screen;
  private Setting.@Nullable Colour open;

  /** The bars of the open colour; kept here because grey has no hue. */
  private final float[] parts = new float[COLOUR_BARS.length];

  /** A handle on a line, from 0 to 1. */
  private record Bar(Object of, float value, int colour, DoubleConsumer setter) {}

  SettingRows(PageScreen screen) {
    this.screen = screen;
  }

  /** Returns the height below the last row; {@code area} says where the first one goes. */
  int draw(Pen pen, List<Setting> settings, Box area) {
    int y = area.y();
    for (Setting setting : settings) {
      int extra = setting.equals(this.open) ? COLOUR_BARS.length * BAR + 4 : 0;
      Box row = new Box(area.x(), y, area.width(), ROW);
      pen.card(new Box(row.x(), y, row.width(), ROW + extra));
      int control = Math.min(CONTROL, row.width() / 2);
      Box right = new Box(row.right() - control - SIDE, y, control, ROW);
      String name = Pen.fit(setting.name(), right.x() - row.x() - 10);
      pen.text(name, row.x() + SIDE, y + SIDE, Paint.text());
      switch (setting) {
        case Setting.Toggle toggle -> this.toggle(pen, row, toggle);
        case Setting.Slider slider -> this.slider(pen, right, slider);
        case Setting.Choice choice -> this.choice(pen, right.grow(0, -2), choice);
        case Setting.Colour colour -> this.colour(pen, row, colour);
      }
      y += ROW + extra + GAP;
    }
    return y;
  }

  private void toggle(Pen pen, Box row, Setting.Toggle toggle) {
    pen.toggle(toggle, new Box(row.right() - 28, row.y() + 5, 0, 0), toggle.get());
    this.screen.click(row, () -> toggle.set(!toggle.get()));
  }

  private void slider(Pen pen, Box control, Setting.Slider slider) {
    Box line = new Box(control.x(), control.y() + 3, control.width() - NUMBER, BAR);
    DoubleConsumer setter = part -> slider.setPart((float) part);
    this.bar(pen, line, new Bar(slider, slider.part(), Paint.accent(), setter));
    String text = slider.text();
    pen.text(text, control.right() - Lettering.width(text), control.y() + SIDE, Paint.faint());
  }

  private void choice(Pen pen, Box control, Setting.Choice choice) {
    pen.card(choice, control, this.screen.over(pen, control));
    int y = control.y() + 4;
    pen.text("<", control.x() + 5, y, Paint.faint());
    pen.text(">", control.right() - 10, y, Paint.faint());
    String text = Pen.fit(choice.text(), control.width() - 24);
    pen.middle(text, control.x() + control.width() / 2, y, Paint.text());
    int back = control.width() / 3;
    this.screen.click(
        new Box(control.x(), control.y(), back, control.height()),
        () -> choice.set(choice.get() - 1));
    this.screen.click(
        new Box(control.x() + back, control.y(), control.width() - back, control.height()),
        () -> choice.set(choice.get() + 1));
  }

  private void colour(Pen pen, Box row, Setting.Colour colour) {
    Box swatch = new Box(row.right() - 36, row.y() + 4, 30, 12);
    int middle = swatch.x() + 15;
    pen.g().fill(middle - 9, swatch.y(), middle, swatch.bottom(), Glass.faded(Paint.WHITE));
    pen.g().fill(middle, swatch.y(), middle + 9, swatch.bottom(), Glass.faded(GREY));
    Glass.flat(pen.g(), swatch, 6, colour.get());
    Glass.ring(pen.g(), swatch.grow(1), 7, Paint.track());
    this.screen.click(row, () -> this.toggleColour(colour));
    if (colour.equals(this.open)) {
      this.colourBars(pen, colour, row.move(0, ROW));
    }
  }

  private void toggleColour(Setting.Colour colour) {
    if (colour.equals(this.open)) {
      this.open = null;
      return;
    }
    this.open = colour;
    Color c = new Color(colour.get(), true);
    Color.RGBtoHSB(c.getRed(), c.getGreen(), c.getBlue(), this.parts);
    this.parts[OPACITY] = c.getAlpha() / MOST;
  }

  private void colourBars(Pen pen, Setting.Colour colour, Box area) {
    for (int i = 0; i < COLOUR_BARS.length; i++) {
      int y = area.y() + i * BAR;
      pen.text(COLOUR_BARS[i], area.x() + SIDE, y + 3, Paint.faint());
      Box line = new Box(area.x() + BAR_NAME, y, area.width() - BAR_NAME - 10, BAR);
      this.bar(pen, line, this.colourBar(colour, i));
    }
  }

  private Bar colourBar(Setting.Colour colour, int part) {
    int shown =
        switch (part) {
          case HUE -> Color.HSBtoRGB(this.parts[HUE], 1.0F, 1.0F);
          case OPACITY -> Paint.faint();
          default -> colour.get() | OPAQUE;
        };
    return new Bar(
        COLOUR_BARS[part],
        this.parts[part],
        shown,
        value -> {
          this.parts[part] = (float) value;
          colour.set(this.mixed());
        });
  }

  private int mixed() {
    int rgb =
        Color.HSBtoRGB(this.parts[HUE], this.parts[STRENGTH], this.parts[BRIGHTNESS]) & 0xFFFFFF;
    return Math.round(this.parts[OPACITY] * MOST) << 24 | rgb;
  }

  private void bar(Pen pen, Box line, Bar bar) {
    int room = line.width() - KNOB;
    float at = pen.motion().to(new Motion.Key(bar.of, "bar"), bar.value) * room;
    Box track = new Box(line.x(), line.y() + 5, line.width(), 4);
    Glass.flat(pen.g(), track, 2, Paint.track());
    Glass.flat(pen.g(), new Box(line.x(), track.y(), Math.round(at) + KNOB / 2, 4), 2, bar.colour);
    Box knob = new Box(line.x(), line.y() + 2, KNOB, KNOB);
    pen.shifted(
        at,
        0.0F,
        () -> {
          Glass.flat(pen.g(), knob, KNOB / 2, Paint.WHITE);
          Glass.ring(pen.g(), knob, KNOB / 2, KNOB_EDGE);
        });
    this.screen.drag(
        line.grow(3, 0),
        (x, y) -> bar.setter.accept(Math.clamp((x - line.x() - KNOB / 2.0) / room, 0.0, 1.0)));
  }
}
