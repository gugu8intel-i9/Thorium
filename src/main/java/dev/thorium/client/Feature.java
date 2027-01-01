package dev.thorium.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.thorium.Thorium;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Something the player can switch on in the Thorium menu. */
public class Feature {
  public enum Category {
    HUD("HUD"),
    GAME("Game"),
    LOOKS("Looks"),
    CHAT("Chat");

    public final String title;

    Category(String title) {
      this.title = title;
    }
  }

  /** Its name in the settings file, and what the menu says. */
  public record About(String id, String name, String about) {}

  public final String id;
  public final String name;
  public final String about;
  public final Category category;
  private final boolean initial;
  private final List<Setting> settings;
  private boolean on;

  public Feature(Category category, About text, boolean initial, Setting... settings) {
    this.category = category;
    this.id = text.id;
    this.name = text.name;
    this.about = text.about;
    this.initial = initial;
    this.on = initial;
    this.settings = new ArrayList<>(List.of(settings));
  }

  protected final <T extends Setting> T add(T setting) {
    this.settings.add(setting);
    return setting;
  }

  public final List<Setting> settings() {
    return Collections.unmodifiableList(this.settings);
  }

  public final boolean on() {
    return this.on;
  }

  public final void set(boolean on) {
    if (this.on != on) {
      this.on = on;
      ThoriumClient.changed();
    }
  }

  public void reset() {
    this.on = this.initial;
    this.settings.forEach(Setting::reset);
  }

  public JsonObject save() {
    JsonObject json = new JsonObject();
    json.addProperty("on", this.on);
    for (Setting setting : this.settings) {
      json.add(setting.name(), setting.save());
    }
    return json;
  }

  public void load(JsonObject json) {
    if (json.get("on") instanceof JsonPrimitive saved && saved.isBoolean()) {
      this.on = saved.getAsBoolean();
    }
    for (Setting setting : this.settings) {
      if (json.has(setting.name())) {
        try {
          setting.load(json.get(setting.name()));
        } catch (UnsupportedOperationException
            | IllegalStateException
            | IllegalArgumentException e) {
          Thorium.LOGGER.warn("Ignoring a bad value for {} / {}", this.name, setting.name(), e);
          setting.reset();
        }
      }
    }
  }
}
