package dev.thorium.render;

import dev.thorium.config.ThoriumConfig;
import dev.thorium.world.ThoriumWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.Identifier;

/**
 * Minecraft redraws every animated block texture on every tick, at every size it is stored in. Those in view keep doing
 * that; the rest catch up now and then, and nothing is redrawn twice before a frame has shown it.
 */
public final class SpriteAnimation {
   public static final Identifier BLOCK_ATLAS = Identifier.withDefaultNamespace("textures/atlas/blocks.png");
   private static final int IDLE_TICKS = 4;
   private static int frame = 1;
   private static int tick;
   private static boolean active;

   private SpriteAnimation() {
   }

   /** Added to every texture: the last frame a terrain piece in view used it. */
   public interface Seen {
      int thorium$lastSeen();

      void thorium$see(int frame);
   }

   /** Added to every running animation: the texture it belongs to. */
   public interface Owned {
      void thorium$setSprite(SpriteContents sprite);
   }

   public static void nextFrame() {
      frame++;
   }

   public static void see(SpriteContents[] sprites) {
      for (SpriteContents sprite : sprites) {
         ((Seen)sprite).thorium$see(frame);
      }
   }

   public static void beginTick(boolean blockTextures) {
      if (blockTextures) {
         tick++;
      }
      active = blockTextures && ThoriumConfig.get().animateVisibleOnly && Minecraft.getInstance().level != null && ThoriumWorld.INSTANCE.isActive();
   }

   public static void endTick() {
      active = false;
   }

   public static boolean active() {
      return active;
   }

   public static int frame() {
      return frame;
   }

   /** Whether this texture may be redrawn on this tick. */
   public static boolean due(SpriteContents sprite) {
      if (frame - ((Seen)sprite).thorium$lastSeen() <= 1 || (tick + sprite.hashCode()) % IDLE_TICKS == 0) {
         return true;
      }
      // Also drawn outside the terrain, right in front of the player.
      String name = sprite.name().getPath();
      return name.contains("fire") || name.contains("portal");
   }
}
