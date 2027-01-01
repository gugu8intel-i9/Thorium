package dev.thorium.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** One value the player can change in the menu. */
public sealed interface Setting {
  /** The name it is saved under. */
  String name();

  /** Its value, for the file. */
  JsonElement save();

  /** Takes a value from the file. */
  void load(JsonElement json);

  /** Back to how it was at first. */
  void reset();

  /** Takes a yes or no. */
  interface BooleanSetter {
    void set(boolean value);
  }

  /** On or off. */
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

  /** A whole number within limits. */
  final class Slider implements Setting {
    private final String name;
    private final Range range;
    private final Words words;
    private final IntSupplier getter;
    private final IntConsumer setter;
    private int value;

    /** The limits, and the value to begin with. */
    public record Range(int min, int max, int initial) {}

    /** What follows the number, and what it says at 0. */
    public record Words(String unit, String zero) {}

    /** For a value that is kept somewhere else. */
    public record Link(IntSupplier getter, IntConsumer setter) {}

    public Slider(String name, Range range, String unit) {
      this.name = name;
      this.range = range;
      this.words = new Words(unit, "0" + unit);
      this.value = range.initial;
      this.getter = () -> this.value;
      this.setter = v -> this.value = v;
    }

    /** A slider for a value kept somewhere else. */
    public Slider(String name, Range range, Words words, Link link) {
      this.name = name;
      this.range = range;
      this.words = words;
      this.getter = link.getter;
      this.setter = link.setter;
    }

    /** Where between its ends it is, from 0 to 1. */
    public float part() {
      return (this.get() - this.range.min) / (float) (this.range.max - this.range.min);
    }

    public void setPart(float part) {
      this.set(this.range.min + Math.round(part * (this.range.max - this.range.min)));
    }

    public int get() {
      return this.getter.getAsInt();
    }

    public void set(int value) {
      this.setter.accept(Math.clamp(value, this.range.min, this.range.max));
    }

    public String text() {
      return this.get() == 0 ? this.words.zero : this.get() + this.words.unit;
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
      this.set(this.range.initial);
    }
  }

  /** One of a few named options. */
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
      this.value = Integer.parseUnsignedInt(json.getAsString().replace("#", ""), 16);
    }

    @Override
    public void reset() {
      this.value = this.initial;
    }
  }
}
