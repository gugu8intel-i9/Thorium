package dev.thorium.client.hud;

import dev.thorium.client.Box;
import dev.thorium.client.Clicks;
import dev.thorium.client.Feature.About;
import dev.thorium.client.Glass;
import dev.thorium.client.Lettering;
import dev.thorium.client.Lettering.Line;
import dev.thorium.client.Setting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Shows the movement keys and mouse buttons, lit while pressed. */
public final class KeysHud extends HudItem {
  private static final int KEY = 18;
  private static final int GAP = 2;
  private static final int DARK = 0xFF14181E;
  private static final int WIDTH = 3 * KEY + 2 * GAP;
  private static final int SPACE = 10;
  private static final int RADIUS = 6;
  private static final int LETTER = 7;
  private final Setting.Colour pressed = this.add(new Setting.Colour("Pressed tint", 0xD9FFFFFF));
  private final Setting.Toggle mouse = this.add(new Setting.Toggle("Mouse buttons", true));
  private final Setting.Toggle space = this.add(new Setting.Toggle("Space bar", true));

  public KeysHud() {
    super(
        new About("keys", "Keystrokes", "Movement keys and mouse buttons, lit while pressed"),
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
    Options options = mc.options;
    int step = KEY + GAP;
    this.key(g, options.keyUp, step, 0);
    this.key(g, options.keyLeft, 0, step);
    this.key(g, options.keyDown, step, step);
    this.key(g, options.keyRight, 2 * step, step);
    int y = 2 * step;
    if (this.mouse.get()) {
      int half = (WIDTH - GAP) / 2;
      Box left = new Box(0, y, half, KEY);
      this.button(g, left, options.keyAttack.isDown(), label("LMB", Clicks.LEFT));
      Box right = left.move(half + GAP, 0);
      this.button(g, right, options.keyUse.isDown(), label("RMB", Clicks.RIGHT));
      y += step;
    }
    if (this.space.get()) {
      this.spaceBar(g, options.keyJump.isDown(), y);
    }
  }

  private void spaceBar(GuiGraphicsExtractor g, boolean down, int y) {
    this.button(g, new Box(0, y, WIDTH, SPACE), down, "");
    Box line = new Box(WIDTH / 3, y + SPACE / 2 - 1, WIDTH - 2 * (WIDTH / 3), 2);
    Glass.flat(g, line, 1, down ? DARK : this.textColour.get());
  }

  private static String label(String name, Clicks clicks) {
    int count = clicks.perSecond();
    return count == 0 ? name : String.valueOf(count);
  }

  private void key(GuiGraphicsExtractor g, KeyMapping key, int x, int y) {
    String name = key.getTranslatedKeyMessage().getString();
    this.button(
        g, new Box(x, y, KEY, KEY), key.isDown(), name.length() > 2 ? name.substring(0, 1) : name);
  }

  private void button(GuiGraphicsExtractor g, Box box, boolean down, String text) {
    Glass.pane(g, box, RADIUS, down ? this.pressed.get() : this.backColour.get());
    if (!text.isEmpty()) {
      int x = box.x() + (box.width() - Lettering.width(text) + 1) / 2;
      int y = box.y() + (box.height() - LETTER) / 2;
      Lettering.draw(
          g, x, y, down ? new Line(text, DARK, false) : this.line(text, this.textColour.get()));
    }
  }
}
