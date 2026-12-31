package dev.thorium.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** One value the player can change in the menu. */
public sealed interface Setting {
   String name();

   JsonElement save();

   void load(JsonElement json);

   void reset();

   interface BooleanSetter {
      void set(boolean value);
   }

   final class Toggle implements Setting {
      private final String name;
      private final boolean initial;
      private final BooleanSupplier getter;
      private final BooleanSetter setter;
      private boolean value;

      public Toggle(String name, boolean initial) {
         this.name = name;
         this.initial = initial;
         this.value = initial;
         this.getter = () -> this.value;
         this.setter = v -> this.value = v;
      }

      /** A switch for a value kept somewhere else. */
      public Toggle(String name, boolean initial, BooleanSupplier getter, BooleanSetter setter) {
         this.name = name;
         this.initial = initial;
         this.getter = getter;
         this.setter = setter;
      }

      public boolean get() {
         return this.getter.getAsBoolean();
      }

      public void set(boolean value) {
         this.setter.set(value);
      }

      @Override
      public String name() {
         return this.name;
      }

      @Override
      public JsonElement save() {
         return new JsonPrimitive(this.get());
      }

      @Override
      public void load(JsonElement json) {
         this.set(json.getAsBoolean());
      }

      @Override
      public void reset() {
         this.set(this.initial);
      }
   }

   final class Slider implements Setting {
      private final String name;
      private final String unit;
      private final String zero;
      private final int initial;
      private final IntSupplier getter;
      private final IntConsumer setter;
      public final int min;
      public final int max;
      private int value;

      public Slider(String name, int min, int max, int initial, String unit) {
         this.name = name;
         this.min = min;
         this.max = max;
         this.initial = initial;
         this.unit = unit;
         this.zero = "0" + unit;
         this.value = initial;
         this.getter = () -> this.value;
         this.setter = v -> this.value = v;
      }

      /** A slider for a value kept somewhere else; zero is what it says at 0. */
      public Slider(String name, int min, int max, int initial, String unit, String zero, IntSupplier getter, IntConsumer setter) {
         this.name = name;
         this.min = min;
         this.max = max;
         this.initial = initial;
         this.unit = unit;
         this.zero = zero;
         this.getter = getter;
         this.setter = setter;
      }

      public int get() {
         return this.getter.getAsInt();
      }

      public void set(int value) {
         this.setter.accept(Math.clamp(value, this.min, this.max));
      }

      public String text() {
         return this.get() == 0 ? this.zero : this.get() + this.unit;
      }

      @Override
      public String name() {
         return this.name;
      }

      @Override
      public JsonElement save() {
         return new JsonPrimitive(this.get());
      }

      @Override
      public void load(JsonElement json) {
         this.set(json.getAsInt());
      }

      @Override
      public void reset() {
         this.set(this.initial);
      }
   }

   final class Choice implements Setting {
      private final String name;
      private final int initial;
      public final List<String> options;
      private int index;

      public Choice(String name, int initial, String... options) {
         this.name = name;
         this.initial = initial;
         this.index = initial;
         this.options = List.of(options);
      }

      public int get() {
         return this.index;
      }

      public void set(int index) {
         this.index = Math.floorMod(index, this.options.size());
      }

      public String text() {
         return this.options.get(this.index);
      }

      @Override
      public String name() {
         return this.name;
      }

      @Override
      public JsonElement save() {
         return new JsonPrimitive(this.text());
      }

      @Override
      public void load(JsonElement json) {
         int found = this.options.indexOf(json.getAsString());
         this.index = found < 0 ? this.initial : found;
      }

      @Override
      public void reset() {
         this.index = this.initial;
      }
   }

   /** A colour with see-through amount, 0xAARRGGBB. */
   final class Colour implements Setting {
      private final String name;
      private final int initial;
      private int value;

      public Colour(String name, int initial) {
         this.name = name;
         this.initial = initial;
         this.value = initial;
      }

      public int get() {
         return this.value;
      }

      public void set(int value) {
         this.value = value;
      }

      @Override
      public String name() {
         return this.name;
      }

      @Override
      public JsonElement save() {
         return new JsonPrimitive(String.format("#%08X", this.value));
      }

      @Override
      public void load(JsonElement json) {
         this.value = Integer.parseUnsignedInt(json.getAsString().substring(1), 16);
      }

      @Override
      public void reset() {
         this.value = this.initial;
      }
   }
}
