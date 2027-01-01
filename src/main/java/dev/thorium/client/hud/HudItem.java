package dev.thorium.client.hud;

import com.google.gson.JsonObject;
import dev.thorium.client.Box;
import dev.thorium.client.Feature;
import dev.thorium.client.Glass;
import dev.thorium.client.Lettering.Line;
import dev.thorium.client.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;

/** A feature that shows something on screen, at a place and size the player picks. */
public abstract class HudItem extends Feature {
  private static final float MIN_SCALE = 0.5F;
  private static final float MAX_SCALE = 3.0F;
  private static final int WHITE = 0xFFFFFFFF;
  private static final int DARK_GLASS = 0x73121820;
  protected final Setting.Colour textColour;
  protected final Setting.Colour backColour;
  protected final Setting.Toggle shadow;
  private final Place initialPlace;
  private Place place;
  private float scale = 1.0F;

  /**
   * Which edge or middle it is measured from (0, 1, 2), and how far from there. Keeps its place
   * when the window changes size.
   */
  public record Place(int sideX, int sideY, int x, int y) {}

  /** Where it goes until the player moves it. */
  protected HudItem(About about, Place place) {
    Setting.Colour text = new Setting.Colour("Text colour", WHITE);
    Setting.Colour back = new Setting.Colour("Glass tint", DARK_GLASS);
    Setting.Toggle under = new Setting.Toggle("Shadow under text", false);
    super(Category.HUD, about, false, text, back, under);
    this.textColour = text;
    this.backColour = back;
    this.shadow = under;
    this.initialPlace = place;
    this.place = place;
  }

  /** Width and height before scaling. */
  public abstract int width();

  abstract int height();

  /** Draws with the top left corner at 0, 0. */
  protected abstract void draw(GuiGraphicsExtractor g, Minecraft mc);

  /** Whether there is anything to show right now; the HUD editor shows it anyway. */
  protected boolean visible(Minecraft mc) {
    return true;
  }

  /** Called before drawing, so sizes match what is about to be drawn. */
  protected void refresh(Minecraft mc, boolean preview) {
    // Most items have nothing to work out beforehand.
  }

  /** The glass behind this item. */
  protected final void pane(GuiGraphicsExtractor g, int radius) {
    Glass.pane(g, new Box(0, 0, this.width(), this.height()), radius, this.backColour.get());
  }

  /** A line of text in the item's own style. */
  protected final Line line(String text, int colour) {
    return new Line(text, colour, this.shadow.get());
  }

  /** Draws it where it belongs; {@code preview} is for the editor. */
  public final void show(GuiGraphicsExtractor g, Minecraft mc, boolean preview) {
    this.refresh(mc, preview);
    if (!preview && !this.visible(mc)) {
      return;
    }
    Matrix3x2fStack pose = g.pose();
    pose.pushMatrix();
    pose.translate(this.left(g.guiWidth()), this.top(g.guiHeight()));
    pose.scale(this.scale, this.scale);
    this.draw(g, mc);
    pose.popMatrix();
  }

  /** Its left edge on a screen this wide. */
  public final int left(int screen) {
    return side(this.place.sideX, this.place.x, screen, this.scaledWidth());
  }

  /** Its top edge on a screen this high. */
  public final int top(int screen) {
    return side(this.place.sideY, this.place.y, screen, this.scaledHeight());
  }

  private static int side(int side, int offset, int screen, int size) {
    int at =
        switch (side) {
          case 0 -> offset;
          case 1 -> (screen - size) / 2 + offset;
          default -> screen - size - offset;
        };
    return Math.clamp(at, 0, Math.max(0, screen - size));
  }

  /** Its width on the screen. */
  public final int scaledWidth() {
    return Math.round(this.width() * this.scale);
  }

  /** Its height on the screen. */
  public final int scaledHeight() {
    return Math.round(this.height() * this.scale);
  }

  /** Puts the top left corner here, measured from whichever third of the screen it is in. */
  public final void moveTo(int left, int top, int screenWidth, int screenHeight) {
    int sideX = third(left + this.scaledWidth() / 2, screenWidth);
    int sideY = third(top + this.scaledHeight() / 2, screenHeight);
    this.place =
        new Place(
            sideX,
            sideY,
            offset(sideX, left, screenWidth, this.scaledWidth()),
            offset(sideY, top, screenHeight, this.scaledHeight()));
  }

  private static int third(int centre, int screen) {
    return Math.clamp(centre * 3L / Math.max(1, screen), 0, 2);
  }

  private static int offset(int side, int at, int screen, int size) {
    return switch (side) {
      case 0 -> at;
      case 1 -> at - (screen - size) / 2;
      default -> screen - size - at;
    };
  }

  /** How much bigger than normal it is drawn. */
  public final float scale() {
    return this.scale;
  }

  public final void setScale(float scale) {
    this.scale = Math.clamp(Math.round(scale * 20.0F) / 20.0F, MIN_SCALE, MAX_SCALE);
  }

  /** Puts it back where it was at first. */
  public final void resetPlace() {
    this.place = this.initialPlace;
    this.scale = 1.0F;
  }

  @Override
  public void reset() {
    super.reset();
    this.resetPlace();
  }

  @Override
  public JsonObject save() {
    JsonObject json = super.save();
    json.addProperty("sideX", this.place.sideX);
    json.addProperty("sideY", this.place.sideY);
    json.addProperty("x", this.place.x);
    json.addProperty("y", this.place.y);
    json.addProperty("scale", this.scale);
    return json;
  }

  @Override
  public void load(JsonObject json) {
    super.load(json);
    if (json.has("scale")) {
      this.place =
          new Place(
              Math.clamp(json.get("sideX").getAsInt(), 0, 2),
              Math.clamp(json.get("sideY").getAsInt(), 0, 2),
              json.get("x").getAsInt(),
              json.get("y").getAsInt());
      this.setScale(json.get("scale").getAsFloat());
    }
  }
}
