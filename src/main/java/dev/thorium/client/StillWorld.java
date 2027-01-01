package dev.thorium.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.GpuFormat;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * Behind Thorium's menu the world is only a backdrop, so it is drawn up to ten times a second. The
 * frames between show a kept picture of it, which leaves the computer free for the menu.
 */
public final class StillWorld {
  private static final long RESTING_NANOS = 100_000_000L;

  /** On a slow computer the world gets a fifth of the time at most. */
  private static final long SHARE = 4L;

  /** While something in the menu moves, which a slow frame would spoil. */
  private static final long MOVING_NANOS = 1_000_000_000L;

  @Nullable private static RenderTarget picture;

  /** When the last frame with the world began and was done, and how long it took altogether. */
  private static long drawnAt;

  private static long began;
  private static long cost;
  private static boolean skipping;

  /** A screen that sits on top of the world. */
  public interface Backdrop {
    /** Whether something on it is moving right now. */
    boolean moving();
  }

  private StillWorld() {}

  @Nullable
  private static Backdrop menu() {
    return Minecraft.getInstance().gui.screen() instanceof Backdrop menu ? menu : null;
  }

  /** Called once for each frame, before the world is prepared: whether to leave it out. */
  public static boolean skipNext() {
    RenderTarget kept = picture;
    Backdrop menu = menu();
    if (kept != null && menu == null) {
      kept.destroyBuffers();
      picture = null;
    }
    long now = System.nanoTime();
    if (!skipping) {
      cost = now - began;
    }
    skipping =
        kept != null && menu != null && fits(kept) && now - drawnAt < rest(cost, menu.moving());
    if (!skipping) {
      began = now;
    }
    return skipping;
  }

  /** How long the kept picture stays after a frame with the world that took this long. */
  static long rest(long cost, boolean moving) {
    return moving ? MOVING_NANOS : Math.clamp(cost * SHARE, RESTING_NANOS, MOVING_NANOS);
  }

  private static boolean fits(RenderTarget kept) {
    return kept.width == Minecraft.getInstance().getWindow().getWidth()
        && kept.height == Minecraft.getInstance().getWindow().getHeight();
  }

  /** Whether this frame leaves out the world. */
  public static boolean skipping() {
    return skipping;
  }

  /** Keeps the finished world, or puts the kept one back; called before the menu is drawn. */
  public static void beforeMenu() {
    if (menu() == null || Minecraft.getInstance().level == null) {
      return;
    }
    RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
    if (skipping && picture != null) {
      main.copyColorFrom(picture);
      return;
    }
    RenderTarget kept = sized(picture, main);
    kept.copyColorFrom(main);
    picture = kept;
    drawnAt = System.nanoTime();
  }

  private static RenderTarget sized(@Nullable RenderTarget target, RenderTarget main) {
    if (target == null) {
      return new TextureTarget(
          "Thorium still world", main.width, main.height, GpuFormat.RGBA8_UNORM, null);
    }
    if (target.width != main.width || target.height != main.height) {
      target.resize(main.width, main.height);
    }
    return target;
  }
}
