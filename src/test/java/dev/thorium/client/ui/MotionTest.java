package dev.thorium.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MotionTest {
  private static final String KEY = "knob";
  private static final float FRAME = 1.0F / 60.0F;
  private final Motion motion = new Motion();

  private void frames(int count) {
    for (int i = 0; i < count; i++) {
      this.motion.pass(FRAME);
    }
  }

  @Test
  void startsWhereItIsFirstAskedToBe() {
    assertEquals(1.0F, this.motion.to(KEY, true));
    assertFalse(this.motion.moving());
  }

  @Test
  void glidesInsteadOfJumping() {
    this.motion.to(KEY, false);
    this.motion.to(KEY, true);
    this.frames(3);
    float at = this.motion.to(KEY, true);
    assertTrue(at > 0.05F && at < 0.95F, "at " + at);
    assertTrue(this.motion.moving());
  }

  @Test
  void arrivesSoonAndRests() {
    this.motion.to(KEY, false);
    this.motion.to(KEY, true);
    this.frames(60);
    assertEquals(1.0F, this.motion.to(KEY, true));
    assertFalse(this.motion.moving());
  }

  @Test
  void takesAsLongAtLowFps() {
    Motion slow = new Motion();
    slow.to(KEY, false);
    slow.to(KEY, true);
    this.motion.to(KEY, false);
    this.motion.to(KEY, true);
    slow.pass(0.1F);
    this.frames(6);
    assertEquals(this.motion.to(KEY, true), slow.to(KEY, true), 0.05F);
  }

  @Test
  void staysCalmAfterPauses() {
    this.motion.to(KEY, false);
    this.motion.to(KEY, true);
    this.motion.pass(1000.0F);
    float at = this.motion.to(KEY, true);
    assertTrue(at > 0.0F && at < 1.1F, "at " + at);
  }
}
