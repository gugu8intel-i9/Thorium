package dev.thorium.client.ui;

import dev.thorium.client.Profiles;

/** The colours of the Thorium menu. */
final class Paint {
  static final int[] ACCENTS = {
    0xFF2F7FF0, 0xFF12A08C, 0xFF3C9F45, 0xFFD9730D, 0xFFD63F57, 0xFFC04496, 0xFF8257E0, 0xFF6B7684
  };
  static final int WHITE = 0xFFFFFFFF;

  private Paint() {}

  /** A colour between two others: 0 is the first, 1 the second. */
  static int mix(int from, int to, float part) {
    float by = Math.clamp(part, 0.0F, 1.0F);
    int mixed = 0;
    for (int shift = 0; shift < 32; shift += 8) {
      int a = from >>> shift & 0xFF;
      int b = to >>> shift & 0xFF;
      mixed |= Math.round(a + (b - a) * by) << shift;
    }
    return mixed;
  }

  static int accent() {
    return ACCENTS[Math.floorMod(Profiles.accent(), ACCENTS.length)];
  }

  /** The big pane the menu sits on. */
  static int panel() {
    return Profiles.light() ? 0xB8F2F5FA : 0xAD10151C;
  }

  static int card() {
    return Profiles.light() ? 0x8CFFFFFF : 0x17FFFFFF;
  }

  static int cardHover() {
    return Profiles.light() ? 0xD9FFFFFF : 0x2EFFFFFF;
  }

  static int text() {
    return Profiles.light() ? 0xFF1B1F24 : 0xFFF7F9FC;
  }

  static int faint() {
    return Profiles.light() ? 0xFF4A535E : 0xFFCBD3DD;
  }

  static int track() {
    return Profiles.light() ? 0x40101820 : 0x38FFFFFF;
  }
}
