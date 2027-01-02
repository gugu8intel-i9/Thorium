package dev.thorium.render;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.gpu.GlIds;
import dev.thorium.misc.PartCosts;
import dev.thorium.nativebridge.Land;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.util.Util;
import org.joml.Matrix4f;

/** The numbers the Rust core needs to draw terrain, at the places it looks for them. */
final class FrameBlock {
  private static final int TRANSLUCENT = 0;
  private static final int COLOR = 1;
  private static final int DEPTH = 2;
  private static final int WIDTH = 3;
  private static final int HEIGHT = 4;
  private static final int SKY = 5;
  private static final int FOG = 6;
  private static final int PROJECTION = 9;
  private static final int ATLAS = 12;
  private static final int ATLAS_WIDTH = 13;
  private static final int ATLAS_HEIGHT = 14;
  private static final int ATLAS_LEVELS = 15;
  private static final int LIGHTMAP = 16;
  private static final int FAST_SAMPLING = 17;
  private static final int SMOOTH_SAMPLING = 18;
  private static final int ANISOTROPY = 19;
  private static final int SIMPLE_MIP = 20;
  private static final int WATER_MASK = 21;
  private static final int PIECE_QUADS = 22;
  private static final int TIME = 23;
  private static final int MAY_KEEP = 24;
  private static final int TICK = 25;
  private static final int VARIANT = 26;
  private static final int INTS = 27;
  private static final int MATRIX_FLOATS = 16;
  private static final int FADE = 16;
  private static final int FLOATS = 17;
  private static final int QUADS_IN_A_PIECE = 4096;
  private static final double MILLIS = 1000.0;
  private final MemorySegment ints = Land.memory(ValueLayout.JAVA_INT, INTS);
  private final MemorySegment floats = Land.memory(ValueLayout.JAVA_FLOAT, FLOATS);
  private final float[] matrix = new float[MATRIX_FLOATS];

  MemorySegment ints() {
    return this.ints;
  }

  MemorySegment floats() {
    return this.floats;
  }

  private void set(int index, int value) {
    this.ints.setAtIndex(ValueLayout.JAVA_INT, index, value);
  }

  private void set(int index, boolean value) {
    this.set(index, value ? 1 : 0);
  }

  private void set(int index, GpuBufferSlice buffer) {
    this.set(index, GlIds.buffer(buffer.buffer()));
    this.set(index + 1, (int) buffer.offset());
    this.set(index + 2, (int) buffer.length());
  }

  void target(DrawTarget target, GpuBufferSlice fog, GpuBufferSlice projection) {
    this.set(COLOR, target.color());
    this.set(DEPTH, target.depth());
    this.set(WIDTH, target.width());
    this.set(HEIGHT, target.height());
    this.set(SKY, target.sky());
    this.set(FOG, fog);
    this.set(PROJECTION, projection);
  }

  void view(Matrix4f viewProjection) {
    viewProjection.get(this.matrix);
    MemorySegment.copy(this.matrix, 0, this.floats, ValueLayout.JAVA_FLOAT, 0L, MATRIX_FLOATS);
    double fadeSeconds = Minecraft.getInstance().options.chunkSectionFadeInTime().get();
    this.floats.setAtIndex(ValueLayout.JAVA_FLOAT, FADE, (float) (fadeSeconds * MILLIS));
    this.set(TIME, (int) Util.getMillis());
  }

  void textures(int sampling) {
    this.atlas(
        Minecraft.getInstance()
            .getTextureManager()
            .getTexture(SpriteAnimation.BLOCK_ATLAS)
            .textureView()
            .texture());
    this.set(LIGHTMAP, GlIds.texture(Minecraft.getInstance().gameRenderer.lightmap().texture()));
    this.filtering(Minecraft.getInstance().options, sampling);
  }

  private void atlas(GpuTexture atlas) {
    this.set(ATLAS, GlIds.texture(atlas));
    this.set(ATLAS_WIDTH, atlas.getWidth(0));
    this.set(ATLAS_HEIGHT, atlas.getHeight(0));
    this.set(ATLAS_LEVELS, atlas.getMipLevels());
  }

  private void filtering(Options options, int sampling) {
    TextureFilteringMethod filtering = options.textureFiltering().get();
    boolean smooth =
        filtering == TextureFilteringMethod.RGSS
            && !PartCosts.skips(PartCosts.Part.SMOOTH_TEXTURES);
    boolean fast = ThoriumConfig.get().fastTextureFiltering && !smooth;
    int fastKind = sampling == TerrainVariant.NEAREST_MIP ? 2 : 1;
    this.set(FAST_SAMPLING, fast ? fastKind : 0);
    this.set(SMOOTH_SAMPLING, smooth);
    boolean anisotropic =
        filtering == TextureFilteringMethod.ANISOTROPIC
            && sampling == TerrainVariant.NORMAL_SAMPLING;
    this.set(ANISOTROPY, anisotropic ? options.maxAnisotropyValue() : 1);
    this.set(SIMPLE_MIP, sampling == TerrainVariant.SIMPLE_MIP);
  }

  /** {@code inPieces} hands each kind to the driver bit by bit. */
  void pass(boolean translucent, int waterMask, boolean inPieces) {
    this.set(TRANSLUCENT, translucent);
    this.set(WATER_MASK, translucent ? waterMask : 0);
    this.set(PIECE_QUADS, inPieces ? QUADS_IN_A_PIECE : 0);
  }

  /** Whether a picture of the land kept since this tick may be shown instead. */
  void keeping(boolean mayKeep, TerrainVariant variant) {
    this.set(MAY_KEEP, mayKeep);
    this.set(TICK, SpriteAnimation.ticks());
    this.set(VARIANT, variant.hashCode());
  }
}
