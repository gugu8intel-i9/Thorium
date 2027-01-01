package dev.thorium.client.ui;

import java.util.HashMap;
import java.util.Map;

/** Numbers on springs: they glide to where they should be, a touch too far, and settle. */
final class Motion {
  private static final float PULL = 420.0F;
  private static final float DRAG = 32.0F;
  private static final float STEP = 1.0F / 240.0F;

  /** After a slow frame, carry on from here instead of jumping to the end. */
  private static final float LONGEST = 0.1F;

  private static final float NEAR = 0.002F;
  private final Map<Object, Spring> springs = new HashMap<>();
  private float left;
  private boolean moving;

  /** Names one number: what it belongs to, and which of its numbers it is. */
  record Key(Object of, String what) {}

  private static final class Spring {
    private float at;
    private float speed;
    private float target;

    Spring(float at) {
      this.at = at;
      this.target = at;
    }

    void step() {
      this.speed += ((this.target - this.at) * PULL - this.speed * DRAG) * STEP;
      this.at += this.speed * STEP;
    }

    /** Stops it once nobody could see the rest; returns whether it still moves. */
    boolean moves() {
      if (Math.abs(this.target - this.at) >= NEAR || Math.abs(this.speed) >= NEAR * DRAG) {
        return true;
      }
      this.at = this.target;
      this.speed = 0.0F;
      return false;
    }
  }

  /** Moves everything on by this many seconds. */
  void pass(float seconds) {
    this.left += Math.min(seconds, LONGEST);
    while (this.left >= STEP) {
      this.springs.values().forEach(Spring::step);
      this.left -= STEP;
    }
    this.moving = false;
    for (Spring spring : this.springs.values()) {
      this.moving |= spring.moves();
    }
  }

  /** Sends a number to a place and returns where it is now; a new one starts there. */
  float to(Object key, float target) {
    Spring spring = this.springs.computeIfAbsent(key, k -> new Spring(target));
    this.moving |= spring.target != target;
    spring.target = target;
    return spring.at;
  }

  /** The same for a yes or no: 1 or 0. */
  float to(Object key, boolean target) {
    return this.to(key, target ? 1.0F : 0.0F);
  }

  /** Puts a number somewhere at once. */
  void put(Object key, float at) {
    this.springs.put(key, new Spring(at));
  }

  /** Whether anything is still on its way. */
  boolean moving() {
    return this.moving;
  }

  /** Forgets everything. */
  void clear() {
    this.springs.clear();
    this.moving = false;
  }
}
