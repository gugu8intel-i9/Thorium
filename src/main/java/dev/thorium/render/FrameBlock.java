package dev.thorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.gpu.GlIds;
import dev.thorium.gpu.TerrainDrawing;
import dev.thorium.misc.PartCosts;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** The numbers the Rust core needs to draw terrain, at the places it looks for them. */
final class FrameBlock {
  private static final int TRANSLUCENT = 0;
  private static final int TIER = 1;
  private static final int GPU_LISTED = 2;
  private static final int COLOR = 3;
  private static final int DEPTH = 4;
  private static final int WIDTH = 5;
  private static final int HEIGHT = 6;
  private static final int FOG = 7;
  private static final int PROJECTION = 10;
  private static final int ATLAS = 13;
  private static final int ATLAS_WIDTH = 14;
  private static final int ATLAS_HEIGHT = 15;
  private static final int LIGHTMAP = 16;
  private static final int MATERIALS = 17;
  private static final int FAST_SAMPLING = 18;
  private static final int SMOOTH_SAMPLING = 19;
  private static final int ANISOTROPY = 20;
  private static final int SIMPLE_MIP = 21;
  private static final int DUMMY_ATTRIBUTE = 22;
  private static final int INDEX_BUFFER = 23;
  private static final int FACE_CULLING = 25;
  private static final int ZERO_TO_ONE = 26;
  private static final int CAMERA_BLOCK = 27;
  private static final int TIME = 30;
  private static final int QUAD_TEXTURES = 31;
  private static final int PAGE_TEXTURES = 36;
  private static final int FIRST_COMMAND = 41;
  private static final int COMMAND_COUNT = 46;
  private static final int FIRST_SEGMENT = 51;
  private static final int SEGMENT_COUNT = 56;
  private static final int FLAT = 61;
  private static final int TILES = 62;
  private static final int PLAIN_VERTICES = 63;
  private static final int VERTEX_BUFFERS = 64;
  private static final int PIECE_QUADS = 69;
  private static final int SKY = 70;
  private static final int WATER_MASK = 71;
  private static final int TILE_SIZE = 72;
  private static final int INTS = 73;
  private static final int MATRIX_FLOATS = 16;
  private static final int FADE = 19;
  private static final int FLOATS = 20;
  private static final int QUADS_IN_A_PIECE = 4096;
  private static final double MILLIS = 1000.0;
  private final MemorySegment ints = TerrainDrawing.ints(INTS);
  private final MemorySegment floats = TerrainDrawing.floats(FLOATS);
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

  private void set(int index, float value) {
    this.floats.setAtIndex(ValueLayout.JAVA_FLOAT, index, value);
  }

  void target(DrawTarget target, GpuBufferSlice fog, GpuBufferSlice projection) {
    this.set(COLOR, target.color());
    this.set(DEPTH, target.depth());
    this.set(WIDTH, target.width());
    this.set(HEIGHT, target.height());
    this.set(SKY, target.sky());
    this.set(FOG, fog);
    this.set(PROJECTION, projection);
    this.set(ZERO_TO_ONE, RenderSystem.getDevice().getDeviceInfo().isZZeroToOne());
    this.set(TIME, (int) Util.getMillis());
  }

  void camera(Vec3 position, Matrix4f viewProjection) {
    int x = Mth.floor(position.x);
    int y = Mth.floor(position.y);
    int z = Mth.floor(position.z);
    this.set(CAMERA_BLOCK, x);
    this.set(CAMERA_BLOCK + 1, y);
    this.set(CAMERA_BLOCK + 2, z);
    viewProjection.get(this.matrix);
    MemorySegment.copy(this.matrix, 0, this.floats, ValueLayout.JAVA_FLOAT, 0L, MATRIX_FLOATS);
    this.set(MATRIX_FLOATS, (float) (position.x - x));
    this.set(MATRIX_FLOATS + 1, (float) (position.y - y));
    this.set(MATRIX_FLOATS + 2, (float) (position.z - z));
    double fadeSeconds = Minecraft.getInstance().options.chunkSectionFadeInTime().get();
    this.set(FADE, (float) (fadeSeconds * MILLIS));
  }

  void textures(MaterialTable materials, int sampling) {
    this.atlas(
        Minecraft.getInstance()
            .getTextureManager()
            .getTexture(SpriteAnimation.BLOCK_ATLAS)
            .textureView()
            .texture(),
        materials.tiles());
    this.set(TILES, materials.tiles().texture());
    this.set(TILE_SIZE, materials.tiles().size());
    this.set(LIGHTMAP, GlIds.texture(Minecraft.getInstance().gameRenderer.lightmap().texture()));
    Options options = Minecraft.getInstance().options;
    this.set(MATERIALS, materials.texture());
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

  private void atlas(GpuTexture texture, TileStack tiles) {
    this.set(ATLAS, GlIds.texture(texture));
    this.set(ATLAS_WIDTH, texture.getWidth(0));
    this.set(ATLAS_HEIGHT, texture.getHeight(0));
    tiles.sync(texture);
  }

  /** How to draw; {@code inPieces} hands each kind to the driver bit by bit. */
  void style(DrawTier tier, TerrainVariant variant, boolean inPieces) {
    this.set(TIER, tier.code());
    this.set(DUMMY_ATTRIBUTE, variant.dummyAttribute());
    this.set(FLAT, variant.flatFor(tier));
    this.set(FACE_CULLING, ThoriumConfig.get().faceCulling);
    this.set(PIECE_QUADS, inPieces ? QUADS_IN_A_PIECE : 0);
  }

  void pass(boolean translucent, int waterMask) {
    this.set(TRANSLUCENT, translucent);
    this.set(WATER_MASK, translucent ? waterMask : 0);
  }

  void buffers(TerrainStorage storage) {
    TerrainArenas arenas = storage.arenas();
    this.set(INDEX_BUFFER, storage.indexBuffer());
    this.set(PLAIN_VERTICES, arenas.plainVertices());
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      this.set(QUAD_TEXTURES + kind, arenas.quadTexture(kind));
      this.set(PAGE_TEXTURES + kind, arenas.pageTexture(kind));
      this.set(VERTEX_BUFFERS + kind, arenas.vertexBuffer(kind));
    }
  }

  void commands(DrawCommands commands, boolean listedByGpu) {
    this.set(GPU_LISTED, listedByGpu);
    for (int kind = 0; kind < Kind.COUNT; kind++) {
      this.set(FIRST_COMMAND + kind, commands.start(kind));
      this.set(COMMAND_COUNT + kind, commands.count(kind));
      this.set(FIRST_SEGMENT + kind, commands.firstSegment(kind));
      this.set(SEGMENT_COUNT + kind, commands.segments(kind));
    }
  }
}
