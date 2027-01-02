package dev.thorium.render;

import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.thorium.gpu.GlIds;
import dev.thorium.mesh.SpriteRegistry;
import java.nio.ByteBuffer;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * Copies of block textures, one above the other. Each repeats by itself, which the atlas can't do,
 * so a face as wide as many blocks needs one plain lookup for each pixel.
 */
final class TileStack {
  /** What fits in the vertices. */
  private static final int MOST_TILES = 4096;

  private static final int FIRST_LAYERS = 256;
  private static final long MOST_BYTES = 64L << 20;
  private static final int PIXEL_BYTES = 4;
  private static final Identifier USUAL = Identifier.withDefaultNamespace("block/stone");
  private @Nullable SpriteRegistry sprites;
  private int texture;
  private int reader;
  private int layers;
  private int filled;

  /** Tiles as large as the texture of stone, as many as this graphics card takes. */
  static SpriteRegistry.Tiles limits() {
    int size =
        Minecraft.getInstance()
            .getAtlasManager()
            .getAtlasOrThrow(AtlasIds.BLOCKS)
            .getSprite(USUAL)
            .contents()
            .width();
    long room = MOST_BYTES / ((long) size * size * PIXEL_BYTES);
    int most = Math.min(GL11.glGetInteger(GL30.GL_MAX_ARRAY_TEXTURE_LAYERS), MOST_TILES);
    return new SpriteRegistry.Tiles(size, (int) Math.min(room, most));
  }

  void use(SpriteRegistry newSprites) {
    this.sprites = newSprites;
    this.layers = 0;
    this.filled = 0;
  }

  int texture() {
    return this.texture;
  }

  int size() {
    return this.sprites == null ? 1 : this.sprites.limits().size();
  }

  /** Copies the textures found since the last time. */
  void sync(GpuTexture atlas) {
    if (this.sprites == null) {
      return;
    }
    List<SpriteRegistry.Place> added = this.sprites.places(this.filled);
    if (added.isEmpty()) {
      return;
    }
    int levels = Math.min(atlas.getMipLevels(), Integer.numberOfTrailingZeros(this.size()) + 1);
    if (this.filled + added.size() > this.layers) {
      this.create(this.filled + added.size(), levels);
      this.filled = 0;
      added = this.sprites.places(0);
    }
    final int before = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
    if (this.reader == 0) {
      this.reader = GL30.glGenFramebuffers();
    }
    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.reader);
    GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, this.texture);
    for (int level = 0; level < levels; level++) {
      GL30.glFramebufferTexture2D(
          GL30.GL_READ_FRAMEBUFFER,
          GL30.GL_COLOR_ATTACHMENT0,
          GL11.GL_TEXTURE_2D,
          GlIds.texture(atlas),
          level);
      this.copy(added, atlas, level);
    }
    GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, 0);
    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, before);
    this.filled += added.size();
  }

  private void copy(List<SpriteRegistry.Place> places, GpuTexture atlas, int level) {
    int layer = this.filled;
    for (SpriteRegistry.Place place : places) {
      GL12.glCopyTexSubImage3D(
          GL30.GL_TEXTURE_2D_ARRAY,
          level,
          0,
          0,
          layer,
          Math.round(place.u() * atlas.getWidth(0)) >> level,
          Math.round(place.v() * atlas.getHeight(0)) >> level,
          this.size() >> level,
          this.size() >> level);
      layer++;
    }
  }

  private void create(int needed, int levels) {
    if (this.texture != 0) {
      GL11.glDeleteTextures(this.texture);
    }
    this.texture = GL11.glGenTextures();
    this.layers = Math.clamp(needed * 2L, FIRST_LAYERS, MOST_TILES);
    if (this.sprites != null) {
      this.layers = Math.min(this.layers, this.sprites.limits().most());
    }
    GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, this.texture);
    GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL12.GL_TEXTURE_MAX_LEVEL, levels - 1);
    for (int level = 0; level < levels; level++) {
      GL12.glTexImage3D(
          GL30.GL_TEXTURE_2D_ARRAY,
          level,
          GL11.GL_RGBA8,
          this.size() >> level,
          this.size() >> level,
          this.layers,
          0,
          GL11.GL_RGBA,
          GL11.GL_UNSIGNED_BYTE,
          (ByteBuffer) null);
    }
  }
}
