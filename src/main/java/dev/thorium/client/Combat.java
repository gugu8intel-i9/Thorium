package dev.thorium.client;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;

/** Remembers recent hits for the combo and reach displays. */
public final class Combat {
  private static final long COMBO_MS = 2000;
  private static final long REACH_MS = 3000;
  private static int combo;
  private static double reach;
  private static long lastHit;

  private Combat() {}

  static void hit(Entity attacker, Entity target) {
    long now = Util.getMillis();
    combo = now - lastHit < COMBO_MS ? combo + 1 : 1;
    reach = Math.sqrt(target.getBoundingBox().distanceToSqr(attacker.getEyePosition()));
    lastHit = now;
  }

  static void tick(Minecraft mc) {
    if (mc.player == null
        || (mc.player.hurtTime == mc.player.hurtDuration && mc.player.hurtTime > 0)) {
      combo = 0;
    }
  }

  static List<String> comboText() {
    return combo < 2 || Util.getMillis() - lastHit > COMBO_MS
        ? List.of()
        : List.of(combo + "\tcombo");
  }

  static List<String> reachText() {
    return Util.getMillis() - lastHit > REACH_MS || lastHit == 0
        ? List.of()
        : List.of(String.format(Locale.ROOT, "%.2f\tblocks", reach));
  }
}
