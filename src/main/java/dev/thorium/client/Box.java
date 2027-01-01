package dev.thorium.client;

/** A rectangle on screen. */
public record Box(int x, int y, int width, int height) {
  /** The first column to the right of it. */
  public int right() {
    return this.x + this.width;
  }

  /** The first row below it. */
  public int bottom() {
    return this.y + this.height;
  }

  /** Whether a point is inside. */
  public boolean has(double px, double py) {
    return px >= this.x && px < this.right() && py >= this.y && py < this.bottom();
  }

  /** Whether all of the other one is inside this. */
  public boolean holds(Box other) {
    return other.x >= this.x
        && other.y >= this.y
        && other.right() <= this.right()
        && other.bottom() <= this.bottom();
  }

  /** The same middle, with this much more on every side. */
  public Box grow(int by) {
    return this.grow(by, by);
  }

  /** Bigger by this much on each side. */
  public Box grow(int across, int down) {
    return new Box(this.x - across, this.y - down, this.width + 2 * across, this.height + 2 * down);
  }

  /** The same box somewhere else. */
  public Box move(int across, int down) {
    return new Box(this.x + across, this.y + down, this.width, this.height);
  }
}
