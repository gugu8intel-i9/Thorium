package dev.thorium.client.ui;

import dev.thorium.client.Glass;
import dev.thorium.client.Lettering;
import dev.thorium.client.Setting;
import java.awt.Color;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/** Draws a list of settings, one row each, with the control that fits each kind. */
final class SettingRows {
  private static final int ROW = 20;
  private static final int CONTROL = 120;
  private static final int BAR = 14;
  private static final int KNOB = 10;
  private static final String[] COLOUR_BARS = {"Hue", "Strength", "Brightness", "Opacity"};
  private final PageScreen screen;
  private Setting.@Nullable Colour open;

  /**
   * Hue, strength, brightness and opacity of the open colour; kept here because grey has no hue.
   */
  private final float[] parts = new float[4];

  SettingRows(PageScreen screen) {
    this.screen = screen;
  }

  /** Returns the height below the last row. */
  int draw(
      GuiGraphicsExtractor g,
      Font font,
      List<Setting> settings,
      int x,
      int y,
      int width,
      int mouseX,
      int mouseY) {
    for (Setting setting : settings) {
      int control = Math.min(CONTROL, width / 2);
      int left = x + width - control - 6;
      boolean opened = setting == this.open;
      int height = ROW + (opened ? COLOUR_BARS.length * BAR + 4 : 0);
      Paint.card(g, x, y, width, height, false);
      Paint.text(
          g, font, Paint.fit(font, setting.name(), left - x - 10), x + 6, y + 6, Paint.text());
      switch (setting) {
        case Setting.Toggle toggle -> {
          toggle(g, x + width - 28, y + 5, toggle.get());
          this.screen.click(x, y, width, ROW, () -> toggle.set(!toggle.get()));
        }
        case Setting.Slider slider -> {
          int text = 44;
          this.bar(
              g,
              left,
              y + 3,
              control - text,
              (slider.get() - slider.min) / (float) (slider.max - slider.min),
              Paint.accent(),
              part -> slider.set(slider.min + Math.round(part * (slider.max - slider.min))));
          Paint.text(
              g,
              font,
              slider.text(),
              x + width - 6 - Lettering.width(font, slider.text()),
              y + 6,
              Paint.faint());
        }
        case Setting.Choice choice -> {
          boolean hover = this.screen.over(mouseX, mouseY, left, y + 2, control, ROW - 4);
          Glass.card(g, left, y + 2, control, ROW - 4, 8, hover ? Paint.cardHover() : Paint.card());
          Paint.text(g, font, "<", left + 5, y + 6, Paint.faint());
          Paint.text(g, font, ">", left + control - 10, y + 6, Paint.faint());
          Paint.middle(
              g,
              font,
              Paint.fit(font, choice.text(), control - 24),
              left + control / 2,
              y + 6,
              Paint.text());
          this.screen.click(left, y + 2, control / 3, ROW - 4, () -> choice.set(choice.get() - 1));
          this.screen.click(
              left + control / 3,
              y + 2,
              control - control / 3,
              ROW - 4,
              () -> choice.set(choice.get() + 1));
        }
        case Setting.Colour colour -> {
          int swatch = x + width - 36;
          g.fill(swatch + 6, y + 4, swatch + 15, y + 16, 0xFFFFFFFF);
          g.fill(swatch + 15, y + 4, swatch + 24, y + 16, 0xFF808080);
          Glass.flat(g, swatch, y + 4, 30, 12, 6, colour.get());
          Glass.ring(g, swatch - 1, y + 3, 32, 14, 7, Paint.track());
          this.screen.click(x, y, width, ROW, () -> this.toggleColour(colour));
          if (opened) {
            this.colourBars(g, font, colour, x, y + ROW, width);
          }
        }
      }
      y += height + 3;
    }
    return y;
  }

  static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on) {
    Glass.card(g, x, y - 1, 22, 12, 6, on ? Paint.accent() : Paint.track());
    Glass.flat(g, on ? x + 11 : x + 1, y, 10, 10, 5, 0xFFFFFFFF);
  }

  private void toggleColour(Setting.Colour colour) {
    if (this.open == colour) {
      this.open = null;
      return;
    }
    this.open = colour;
    int c = colour.get();
    Color.RGBtoHSB(c >> 16 & 0xFF, c >> 8 & 0xFF, c & 0xFF, this.parts);
    this.parts[3] = (c >>> 24) / 255.0F;
  }

  private void colourBars(
      GuiGraphicsExtractor g, Font font, Setting.Colour colour, int x, int y, int width) {
    int left = x + 70;
    int length = width - 80;
    for (int i = 0; i < COLOUR_BARS.length; i++) {
      int part = i;
      int shown =
          i == 0
              ? Color.HSBtoRGB(this.parts[0], 1.0F, 1.0F)
              : i == 3 ? Paint.faint() : colour.get() | 0xFF000000;
      Paint.text(g, font, COLOUR_BARS[i], x + 6, y + 3, Paint.faint());
      this.bar(
          g,
          left,
          y,
          length,
          this.parts[i],
          shown,
          value -> {
            this.parts[part] = value;
            int rgb = Color.HSBtoRGB(this.parts[0], this.parts[1], this.parts[2]) & 0xFFFFFF;
            colour.set(Math.round(this.parts[3] * 255.0F) << 24 | rgb);
          });
      y += BAR;
    }
  }

  private interface Part {
    void set(float value);
  }

  private void bar(
      GuiGraphicsExtractor g, int x, int y, int length, float value, int colour, Part setter) {
    int knob = Math.round(value * (length - KNOB));
    Glass.flat(g, x, y + 5, length, 4, 2, Paint.track());
    Glass.flat(g, x, y + 5, knob + KNOB / 2, 4, 2, colour);
    Glass.flat(g, x + knob, y + 2, KNOB, KNOB, KNOB / 2, 0xFFFFFFFF);
    Glass.ring(g, x + knob, y + 2, KNOB, KNOB, KNOB / 2, 0x30000000);
    this.screen.zone(
        x - 3,
        y,
        length + 6,
        BAR,
        true,
        (mx, my) ->
            setter.set(Math.clamp((float) (mx - x - KNOB / 2.0) / (length - KNOB), 0.0F, 1.0F)));
  }
}
