package dev.thorium.install;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class LauncherProfilesTest {
  private static final String ENTRY = "{\"name\": \"Thorium\"}";

  @Test
  void addsAnEntryAndKeepsTheRest() {
    String after =
        LauncherProfiles.with("{\"a\": 1, \"profiles\": {\"mine\": {}}, \"b\": 2}", ENTRY);
    assertEquals(
        "{\"a\": 1, \"profiles\": {\n    \"thorium-client\": "
            + ENTRY
            + ",\"mine\": {}}, \"b\": 2}",
        after);
  }

  @Test
  void addsTheFirstEntry() {
    assertEquals(
        "{\"profiles\": {\n    \"thorium-client\": " + ENTRY + "\n  }}",
        LauncherProfiles.with("{\"profiles\": {}}", ENTRY));
  }

  @Test
  void replacesAnOldEntry() {
    String once = LauncherProfiles.with("{\"profiles\": {\"mine\": {}}}", "{\"old\": {}}");
    assertEquals(
        LauncherProfiles.with("{\"profiles\": {\"mine\": {}}}", ENTRY),
        LauncherProfiles.with(once, ENTRY));
  }

  @Test
  void isNotFooledByNamesInsideText() {
    String json = "{\"note\": \"\\\"profiles\\\": {\", \"profiles\": {\"mine\": {}}}";
    assertEquals(
        "{\"note\": \"\\\"profiles\\\": {\", \"profiles\": {\n    \"thorium-client\": "
            + ENTRY
            + ",\"mine\": {}}}",
        LauncherProfiles.with(json, ENTRY));
  }

  @Test
  void refusesDamagedFiles() {
    assertThrows(IllegalArgumentException.class, () -> LauncherProfiles.with("{}", ENTRY));
    assertThrows(
        IllegalArgumentException.class, () -> LauncherProfiles.with("{\"profiles\": {", ENTRY));
  }
}
