package dev.thorium.client.hud;

import dev.thorium.client.Clicks;
import dev.thorium.client.Glass;
import dev.thorium.client.Lettering;
import dev.thorium.client.Setting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Shows the movement keys and mouse buttons, lit while pressed. */
public final class KeysHud extends HudItem {
  private static final int KEY = 18;
  private static final int GAP = 2;
  private static final int DARK = 0xFF14181E;
  private static final int WIDTH = 3 * KEY + 2 * GAP;
  private static final int SPACE = 10;
  private static final int RADIUS = 6;
  private final Setting.Colour pressed = this.add(new Setting.Colour("Pressed tint", 0xD9FFFFFF));
  private final Setting.Toggle mouse = this.add(new Setting.Toggle("Mouse buttons", true));
  private final Setting.Toggle space = this.add(new Setting.Toggle("Space bar", true));

  public KeysHud() {
    super(
        "keys",
        "Keystrokes",
        "Movement keys and mouse buttons, lit while pressed",
        new Place(0, 1, 4, 30));
  }

  @Override
  public int width() {
    return WIDTH;
  }

  @Override
  public int height() {
    return 2 * KEY
        + GAP
        + (this.mouse.get() ? KEY + GAP : 0)
        + (this.space.get() ? SPACE + GAP : 0);
  }

  @Override
  protected void draw(GuiGraphicsExtractor g, Minecraft mc) {
    int step = KEY + GAP;
    this.key(g, mc, mc.options.keyUp, step, 0);
    this.key(g, mc, mc.options.keyLeft, 0, step);
    this.key(g, mc, mc.options.keyDown, step, step);
    this.key(g, mc, mc.options.keyRight, 2 * step, step);
    int y = 2 * step;
    if (this.mouse.get()) {
      int half = (WIDTH - GAP) / 2;
      this.button(g, mc, mc.options.keyAttack.isDown(), label("LMB", Clicks.LEFT), 0, y, half, KEY);
      this.button(
          g, mc, mc.options.keyUse.isDown(), label("RMB", Clicks.RIGHT), half + GAP, y, half, KEY);
      y += step;
    }
    if (this.space.get()) {
      this.button(g, mc, mc.options.keyJump.isDown(), "", 0, y, WIDTH, SPACE);
      Glass.flat(
          g,
          WIDTH / 3,
          y + SPACE / 2 - 1,
          WIDTH - 2 * (WIDTH / 3),
          2,
          1,
          mc.options.keyJump.isDown() ? DARK : this.textColour.get());
    }
  }

  private static String label(String name, Clicks clicks) {
    int count = clicks.perSecond();
    return count == 0 ? name : String.valueOf(count);
  }

  private void key(GuiGraphicsExtractor g, Minecraft mc, KeyMapping key, int x, int y) {
    String name = key.getTranslatedKeyMessage().getString();
    this.button(
        g, mc, key.isDown(), name.length() > 2 ? name.substring(0, 1) : name, x, y, KEY, KEY);
  }

  private void button(
      GuiGraphicsExtractor g,
      Minecraft mc,
      boolean down,
      String text,
      int x,
      int y,
      int width,
      int height) {
    Glass.pane(g, x, y, width, height, RADIUS, down ? this.pressed.get() : this.backColour.get());
    if (!text.isEmpty()) {
      int textX = x + (width - Lettering.width(mc.font, text) + 1) / 2;
      Lettering.draw(
          g,
          mc.font,
          text,
          textX,
          y + (height - 7) / 2,
          down ? DARK : this.textColour.get(),
          this.shadow.get() && !down);
    }
  }
}
