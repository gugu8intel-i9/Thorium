package dev.thorium.client.ui;

import dev.thorium.client.Feature;
import dev.thorium.client.ThoriumClient;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The headings on the left of the menu. */
enum Tab {
  ALL("All"),
  HUD("HUD"),
  GAME("Game"),
  LOOKS("Looks"),
  CHAT("Chat"),
  SPEED("Speed"),
  PROFILES("Profiles"),
  COLOURS("Colours");

  final String title;

  Tab(String title) {
    this.title = title;
  }

  private boolean shows(Feature feature) {
    return this == ALL || this.name().equals(feature.category.name());
  }

  boolean listsFeatures() {
    return this != SPEED && this != PROFILES && this != COLOURS;
  }

  /** Its features; with something typed, all that match, those with it in their name first. */
  List<Feature> find(String typed) {
    if (typed.isEmpty()) {
      return ThoriumClient.features().stream().filter(this::shows).toList();
    }
    String wanted = typed.toLowerCase(Locale.ROOT);
    return ThoriumClient.features().stream()
        .filter(f -> has(f.name, wanted) || has(f.about, wanted))
        .sorted(Comparator.comparing(f -> !has(f.name, wanted)))
        .toList();
  }

  private static boolean has(String text, String wanted) {
    return text.toLowerCase(Locale.ROOT).contains(wanted);
  }
}
