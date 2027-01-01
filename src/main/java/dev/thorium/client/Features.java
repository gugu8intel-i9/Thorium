package dev.thorium.client;

import dev.thorium.client.Feature.Category;

/**
 * The features that aren't on-screen displays. The code that carries them out is in the client
 * mixins.
 */
public final class Features {
  public static final Zoom ZOOM = new Zoom();
  public static final Feature SPRINT =
      new Feature(
          Category.GAME, "sprint", "Always sprint", "Sprint whenever you walk forward", false);
  public static final Feature FULLBRIGHT =
      new Feature(
          Category.LOOKS, "fullbright", "Fullbright", "See in the dark as if it were day", false);
  public static final Time TIME = new Time();
  public static final Weather WEATHER = new Weather();
  public static final Crosshair CROSSHAIR = new Crosshair();
  public static final Outline OUTLINE = new Outline();
  public static final LowFire LOW_FIRE = new LowFire();
  public static final Clean CLEAN = new Clean();
  public static final Feature OWN_NAME =
      new Feature(
          Category.LOOKS,
          "ownname",
          "Your own name",
          "See your name above you in third person",
          false);
  public static final GlassBars GLASS_BARS = new GlassBars();
  public static final GlassMenus GLASS_MENUS = new GlassMenus();
  public static final Chat CHAT = new Chat();

  private Features() {}

  public static final class Zoom extends Feature {
    public final Setting.Slider amount = this.add(new Setting.Slider("Zoom", 2, 10, 4, "x"));
    public final Setting.Toggle smooth = this.add(new Setting.Toggle("Smooth", true));
    public final Setting.Toggle scroll = this.add(new Setting.Toggle("Scroll to change", true));
    public final Setting.Toggle slowMouse =
        this.add(new Setting.Toggle("Slower mouse while zoomed", true));

    Zoom() {
      super(Category.GAME, "zoom", "Zoom", "Hold C to look closer; the key is in Controls", true);
    }
  }

  public static final class Time extends Feature {
    public final Setting.Slider hour = this.add(new Setting.Slider("Hour", 0, 23, 12, ":00"));

    Time() {
      super(
          Category.LOOKS, "time", "Time of day", "Only what you see changes, not the world", false);
    }

    /** Minecraft's day starts at 6:00. */
    public long apply(long ticks) {
      long day = Math.floorDiv(ticks, 24000L);
      return day * 24000L + Math.floorMod(this.hour.get() - 6, 24) * 1000L;
    }
  }

  public static final class Weather extends Feature {
    public final Setting.Choice kind =
        this.add(new Setting.Choice("Weather", 0, "Clear", "Rain", "Thunder"));

    Weather() {
      super(
          Category.LOOKS, "weather", "Weather", "Only what you see changes, not the world", false);
    }
  }

  public static final class Crosshair extends Feature {
    public final Setting.Choice shape =
        this.add(new Setting.Choice("Shape", 0, "Cross", "Dot", "Cross and dot", "Circle"));
    public final Setting.Slider size = this.add(new Setting.Slider("Size", 1, 12, 4, ""));
    public final Setting.Slider gap = this.add(new Setting.Slider("Gap", 0, 8, 2, ""));
    public final Setting.Slider thickness = this.add(new Setting.Slider("Thickness", 1, 4, 1, ""));
    public final Setting.Toggle border = this.add(new Setting.Toggle("Black edge", true));
    public final Setting.Colour colour = this.add(new Setting.Colour("Colour", 0xFFFFFFFF));

    Crosshair() {
      super(Category.LOOKS, "crosshair", "Crosshair", "Your own shape, size and colour", false);
    }
  }

  public static final class Outline extends Feature {
    public final Setting.Colour colour = this.add(new Setting.Colour("Colour", 0xFF4DD0FF));

    Outline() {
      super(
          Category.LOOKS,
          "outline",
          "Block outline",
          "Colour of the line around the block you look at",
          false);
    }
  }

  public static final class LowFire extends Feature {
    public final Setting.Slider lower = this.add(new Setting.Slider("Lower by", 5, 40, 18, "%"));

    LowFire() {
      super(
          Category.LOOKS,
          "lowfire",
          "Low fire",
          "Flames cover less of the screen when you burn",
          false);
    }
  }

  public static final class Clean extends Feature {
    public final Setting.Toggle vignette = this.add(new Setting.Toggle("Hide dark edges", true));
    public final Setting.Toggle scoreboard = this.add(new Setting.Toggle("Hide scoreboard", false));
    public final Setting.Toggle bossBars = this.add(new Setting.Toggle("Hide boss bars", false));

    Clean() {
      super(
          Category.LOOKS,
          "clean",
          "Hide parts",
          "Leave out parts of the screen you don't want",
          false);
    }
  }

  public static final class GlassBars extends Feature {
    private final Setting.Toggle hotbar = this.add(new Setting.Toggle("Hotbar", true));
    private final Setting.Toggle chat = this.add(new Setting.Toggle("Chat", true));
    public final Setting.Colour tint = this.add(new Setting.Colour("Glass tint", 0x73121820));

    GlassBars() {
      super(
          Category.LOOKS,
          "glassbars",
          "Glass hotbar and chat",
          "Draws Minecraft's hotbar and chat as glass too",
          true);
    }

    public boolean hotbar() {
      return this.on() && this.hotbar.get();
    }

    public boolean chat() {
      return this.on() && this.chat.get();
    }
  }

  public static final class GlassMenus extends Feature {
    public final Setting.Toggle buttons = this.add(new Setting.Toggle("Buttons and boxes", true));
    public final Setting.Toggle inventories =
        this.add(new Setting.Toggle("Inventories and chests", true));
    public final Setting.Toggle popups = this.add(new Setting.Toggle("Tooltips and pop-ups", true));
    public final Setting.Colour tint = this.add(new Setting.Colour("Glass tint", 0x73121820));

    GlassMenus() {
      super(
          Category.LOOKS,
          "glassmenus",
          "Glass Minecraft menus",
          "Draws Minecraft's own buttons, inventories and pop-ups as glass",
          true);
    }
  }

  public static final class Chat extends Feature {
    public final Setting.Toggle times =
        this.add(new Setting.Toggle("Times (click one to copy)", true));
    public final Setting.Toggle stack =
        this.add(new Setting.Toggle("Join repeated messages", true));

    Chat() {
      super(Category.CHAT, "chat", "Better chat", "Times, joined repeats and copying", false);
    }
  }
}
