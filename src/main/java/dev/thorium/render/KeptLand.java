package dev.thorium.render;

import java.nio.ByteBuffer;
import java.time.Duration;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * A picture of the land, shown again instead of drawing the land while nothing in it has changed:
 * between two game ticks, as long as the player neither moves nor looks around.
 */
final class KeptLand {
  /** One game tick: also while the game is paused, and ticks no longer pass. */
  private static final long LONGEST_NANOS = Duration.ofMillis(50).toNanos();

  private static final int COPIED = GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT;

  /** Everything the picture depends on. */
  record Scene(DrawTarget target, Matrix4f view, Vec3 camera, Moment moment) {}

  /** The game tick, how much land had been uploaded, and the way it is drawn. */
  record Moment(int tick, long uploads, TerrainVariant variant) {}

  private final int[] textures = new int[2];
  private final int[] framebuffers = new int[2];
  private int width;
  private int height;
  private int[] draws = new int[0];
  private @Nullable Scene last;
  private boolean full;
  private long keptAt;

  /** Set if the graphics card can't copy the picture; the land is then always drawn. */
  private boolean broken;

  /** How often this scene, and the one before, came back. */
  private int repeats;

  private int repeatsBefore;

  /** Shows the kept picture if it is still right; otherwise the land has to be drawn. */
  boolean show(Scene scene, DrawCommands commands) {
    if (!scene.equals(this.last) || !commands.same(this.draws)) {
      this.last = scene;
      this.draws = commands.copy();
      this.full = false;
      this.repeatsBefore = this.repeats;
      this.repeats = 0;
      return false;
    }
    this.repeats++;
    this.full = this.full && System.nanoTime() - this.keptAt < LONGEST_NANOS;
    if (this.full) {
      this.copy(scene.target, false);
    }
    return this.full;
  }

  /** Called once the land has been drawn. Keeping it costs a little: only if it may come back. */
  void keep(DrawTarget target) {
    if (!this.broken && this.repeats + this.repeatsBefore > 0) {
      this.keptAt = System.nanoTime();
      this.copy(target, true);
      this.full = !this.broken;
    }
  }

  private void copy(DrawTarget target, boolean keeping) {
    final int drawn = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
    final int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
    final boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
    GL11.glDisable(GL11.GL_SCISSOR_TEST);
    if (this.width != target.width() || this.height != target.height()) {
      this.resize(target);
    }
    attach(this.framebuffers[0], target.color(), target.depth());
    int from = keeping ? 0 : 1;
    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.framebuffers[from]);
    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.framebuffers[1 - from]);
    int w = this.width;
    int h = this.height;
    GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, COPIED, GL11.GL_NEAREST);
    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawn);
    if (scissor) {
      GL11.glEnable(GL11.GL_SCISSOR_TEST);
    }
  }

  private static void attach(int framebuffer, int color, int depth) {
    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
    GL30.glFramebufferTexture2D(
        GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, color, 0);
    GL30.glFramebufferTexture2D(
        GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, depth, 0);
  }

  private void resize(DrawTarget target) {
    this.width = target.width();
    this.height = target.height();
    if (this.framebuffers[0] == 0) {
      GL30.glGenFramebuffers(this.framebuffers);
      GL11.glGenTextures(this.textures);
    }
    final int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
    this.allocate(this.textures[0], target.color(), GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE);
    this.allocate(this.textures[1], target.depth(), GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT);
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
    attach(this.framebuffers[1], this.textures[0], this.textures[1]);
    this.broken =
        GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE;
  }

  /** Copying depths only works between textures of the very same kind. */
  private void allocate(int texture, int like, int format, int type) {
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, like);
    int kind = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
    GL11.glTexImage2D(
        GL11.GL_TEXTURE_2D, 0, kind, this.width, this.height, 0, format, type, (ByteBuffer) null);
  }
}
