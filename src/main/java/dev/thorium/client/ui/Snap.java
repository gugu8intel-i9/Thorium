package dev.thorium.client.ui;

/** Pulls a moving edge to the nearest line another edge or the middle can sit on. */
final class Snap {
  static final int NONE = -1;
  private static final int REACH = 4;
  private static final int SCREEN_EDGE = 4;
  private static final int APART = 2;
  private final int wanted;
  private final int size;
  private int best = REACH + 1;
  private int place;
  private int guide = NONE;

  /** {@code wanted} is where the item's corner would go by itself. */
  Snap(int wanted, int size) {
    this.wanted = wanted;
    this.size = size;
    this.place = wanted;
  }

  /** The lines of the screen: near both ends, and the middle. */
  void screen(int length) {
    this.line(SCREEN_EDGE, SCREEN_EDGE);
    this.line(length - SCREEN_EDGE, length - SCREEN_EDGE - this.size);
    this.line(length / 2, (length - this.size) / 2);
  }

  /** The lines of another item: level with either end, or just next to it. */
  void item(int from, int to) {
    this.line(from, from);
    this.line(to, to - this.size);
    this.line(to + APART, to + APART);
    this.line(from - APART, from - APART - this.size);
  }

  private void line(int at, int corner) {
    int distance = Math.abs(corner - this.wanted);
    if (distance < this.best) {
      this.best = distance;
      this.place = corner;
      this.guide = at;
    }
  }

  int place() {
    return this.place;
  }

  /** The line it was pulled to, or {@link #NONE}. */
  int guide() {
    return this.guide;
  }
}
