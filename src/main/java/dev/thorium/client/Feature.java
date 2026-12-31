package dev.thorium.client;

import com.google.gson.JsonObject;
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

   public final String id;
   public final String name;
   public final String about;
   public final Category category;
   private final boolean initial;
   private final List<Setting> settings = new ArrayList<>();
   private boolean on;

   public Feature(Category category, String id, String name, String about, boolean initial) {
      this.category = category;
      this.id = id;
      this.name = name;
      this.about = about;
      this.initial = initial;
      this.on = initial;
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
      if (json.has("on")) {
         this.on = json.get("on").getAsBoolean();
      }
      for (Setting setting : this.settings) {
         if (json.has(setting.name())) {
            try {
               setting.load(json.get(setting.name()));
            } catch (RuntimeException e) {
               Thorium.LOGGER.warn("Ignoring a bad value for {} / {}", this.name, setting.name());
               setting.reset();
            }
         }
      }
   }
}
