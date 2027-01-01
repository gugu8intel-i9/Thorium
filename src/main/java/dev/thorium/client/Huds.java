package dev.thorium.client;

import dev.thorium.client.hud.ArmourHud;
import dev.thorium.client.hud.EffectsHud;
import dev.thorium.client.hud.FrameGraphHud;
import dev.thorium.client.hud.HudItem;
import dev.thorium.client.hud.HudItem.Place;
import dev.thorium.client.hud.KeysHud;
import dev.thorium.client.hud.TextHud;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Every on-screen display. */
final class Huds {
  static final EffectsHud EFFECTS = new EffectsHud();
  private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
  private static final String[] COMPASS = {
    "South", "South-west", "West", "North-west", "North", "North-east", "East", "South-east"
  };
  private static final int TICKS_PER_SECOND = 20;
  private static final long MEGABYTE = 1024L * 1024L;
  private static final long STARTED = System.nanoTime();

  static final List<HudItem> ALL =
      List.of(
          new TextHud(
              "fps",
              "FPS",
              "Frames per second",
              new Place(0, 0, 4, 4),
              "60\tFPS",
              mc -> List.of(mc.getFps() + "\tFPS")),
          new TextHud(
              "cps",
              "Clicks",
              "Left and right clicks per second",
              new Place(0, 0, 4, 20),
              "0 | 0\tCPS",
              mc -> List.of(Clicks.LEFT.perSecond() + " | " + Clicks.RIGHT.perSecond() + "\tCPS")),
          new TextHud(
              "ping", "Ping", "Delay to the server", new Place(0, 0, 4, 36), "40\tms", Huds::ping),
          new TextHud(
              "position",
              "Coordinates",
              "Where you are, which way you face and the biome",
              new Place(2, 0, 4, 4),
              "0 64 0\nNorth\nPlains",
              Huds::position),
          new KeysHud(),
          new ArmourHud(),
          EFFECTS,
          new FrameGraphHud(),
          new TextHud(
              "clock",
              "Clock",
              "The real time",
              new Place(2, 0, 4, 44),
              "12:00",
              mc -> List.of(LocalTime.now(ZoneId.systemDefault()).format(CLOCK))),
          new TextHud(
              "day",
              "Day",
              "How many days the world has lasted",
              new Place(2, 0, 4, 60),
              "Day 1",
              mc -> List.of("Day " + (mc.level.getOverworldClockTime() / 24000L + 1))),
          new TextHud(
              "speed",
              "Speed",
              "How fast you move",
              new Place(1, 2, 0, 60),
              "4.3\tblocks/s",
              Huds::speed),
          new TextHud(
              "ammo",
              "Arrows",
              "Arrows left while you hold a bow",
              new Place(1, 2, 0, 76),
              "64\tarrows",
              Huds::arrows),
          new TextHud(
              "combo",
              "Combo",
              "Hits in a row without being hit",
              new Place(1, 1, 0, 24),
              "3\tcombo",
              mc -> Combat.comboText()),
          new TextHud(
              "reach",
              "Hit distance",
              "How far away your last hit was",
              new Place(1, 1, 0, 40),
              "2.50\tblocks",
              mc -> Combat.reachText()),
          new TextHud(
              "server",
              "Server",
              "The server you are on",
              new Place(1, 0, 0, 4),
              "play.example.com",
              Huds::server),
          new TextHud(
              "memory",
              "Memory",
              "How much memory the game uses",
              new Place(2, 0, 4, 76),
              "Memory 40%",
              mc -> memory()),
          new TextHud(
              "session",
              "Play time",
              "How long the game has been open",
              new Place(2, 0, 4, 92),
              "Played 0:10",
              mc -> session()));

  private Huds() {}

  private static List<String> ping(Minecraft mc) {
    PlayerInfo info =
        mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
    return info == null || mc.isLocalServer() ? List.of() : List.of(info.getLatency() + "\tms");
  }

  private static List<String> position(Minecraft mc) {
    BlockPos at = mc.player.blockPosition();
    int facing = Math.floorMod(Math.round(mc.player.getYRot() / 45.0F), COMPASS.length);
    String biome =
        mc.level
            .getBiome(at)
            .unwrapKey()
            .map(key -> I18n.get(key.identifier().toLanguageKey("biome")))
            .orElse("");
    return List.of(at.getX() + " " + at.getY() + " " + at.getZ(), COMPASS[facing], biome);
  }

  private static List<String> speed(Minecraft mc) {
    Player player = mc.player;
    Vec3 now = player.position();
    double moved = Math.hypot(now.x - player.xo, now.z - player.zo);
    return List.of(String.format(Locale.ROOT, "%.1f\tblocks/s", moved * TICKS_PER_SECOND));
  }

  private static List<String> arrows(Minecraft mc) {
    ItemStack kind = mc.player.getProjectile(mc.player.getMainHandItem());
    if (kind.isEmpty()) {
      return List.of();
    }
    int count = 0;
    for (int slot = 0; slot < mc.player.getInventory().getContainerSize(); slot++) {
      ItemStack stack = mc.player.getInventory().getItem(slot);
      if (stack.is(kind.getItem())) {
        count += stack.getCount();
      }
    }
    return List.of(count + (count == 1 ? "\tarrow" : "\tarrows"));
  }

  private static List<String> server(Minecraft mc) {
    ServerData server = mc.getCurrentServer();
    return server == null ? List.of() : List.of(server.ip);
  }

  private static List<String> memory() {
    Runtime runtime = Runtime.getRuntime();
    long used = (runtime.totalMemory() - runtime.freeMemory()) / MEGABYTE;
    return List.of("Memory " + used * 100 / (runtime.maxMemory() / MEGABYTE) + "%");
  }

  private static List<String> session() {
    long minutes = (System.nanoTime() - STARTED) / 60_000_000_000L;
    return List.of(String.format(Locale.ROOT, "Played %d:%02d", minutes / 60, minutes % 60));
  }
}
