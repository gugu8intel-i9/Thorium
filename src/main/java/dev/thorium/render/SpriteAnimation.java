package dev.thorium.render;

import dev.thorium.config.ThoriumConfig;
import dev.thorium.world.ThoriumWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Minecraft redraws every animated block texture on every tick, at every size it is stored in.
 * Those in view keep doing that; the rest catch up now and then, and nothing is redrawn twice
 * before a frame has shown it.
 */
public final class SpriteAnimation {
  public static final Identifier BLOCK_ATLAS =
      Identifier.withDefaultNamespace("textures/atlas/blocks.png");
  private static final int IDLE_TICKS = 4;
  private static int frame = 1;
  private static int tick;
  private static boolean active;

  private SpriteAnimation() {}

  /** Added to every texture: the last frame a terrain piece in view used it. */
  public interface Seen {
    /** What Minecraft calls it. */
    Identifier name();

    /** The last frame it was in view. */
    int thoriumLastSeen();

    /** It is in view in this frame. */
    void thoriumSee(int frame);
  }

  /** Added to every running animation: the texture it belongs to. */
  public interface Owned {
    /** Tells the animation which texture it moves. */
    void thoriumSetSprite(Seen sprite);
  }

  static void nextFrame() {
    frame++;
  }

  /** These textures are in view. */
  public static void see(Seen[] sprites) {
    for (Seen sprite : sprites) {
      sprite.thoriumSee(frame);
    }
  }

  /** Called before Minecraft moves the textures of an atlas on. */
  public static void beginTick(boolean blockTextures) {
    if (blockTextures) {
      tick++;
    }
    active =
        blockTextures
            && ThoriumConfig.get().animateVisibleOnly
            && Minecraft.getInstance().level != null
            && ThoriumWorld.INSTANCE.isActive();
  }

  /** Called once it has. */
  public static void endTick() {
    active = false;
  }

  /** Whether textures out of view are being left alone. */
  public static boolean active() {
    return active;
  }

  /** The number of the current frame. */
  public static int frame() {
    return frame;
  }

  /** Counts the game ticks. */
  static int ticks() {
    return tick;
  }

  /** Whether this texture may be redrawn on this tick. */
  public static boolean due(Seen sprite) {
    if (frame - sprite.thoriumLastSeen() <= 1 || (tick + sprite.hashCode()) % IDLE_TICKS == 0) {
      return true;
    }
    // Also drawn outside the terrain, right in front of the player.
    String name = sprite.name().getPath();
    return name.contains("fire") || name.contains("portal");
  }
}
