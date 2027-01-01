package dev.thorium.entity;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import it.unimi.dsi.fastutil.objects.Reference2BooleanMap;
import it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap;
import java.io.IOException;
import java.io.InputStream;
import java.util.BitSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

/** Which pixels of a mob's texture are solid, to know which boxes can't be seen through. */
final class SolidTexture {
  private static final int OPAQUE = 0xFF;
  private static final int ALPHA_SHIFT = 24;
  private static final SolidTexture UNKNOWN = new SolidTexture(0, 0);

  /** By what is on the graphics card, which a change of resource pack replaces. */
  private static final Map<GpuTextureView, SolidTexture> KNOWN = new WeakHashMap<>();

  private final int width;
  private final int height;
  private final BitSet solid;
  private final Reference2BooleanMap<BoxShape> covered = new Reference2BooleanOpenHashMap<>();

  private SolidTexture(int width, int height) {
    this.width = width;
    this.height = height;
    this.solid = new BitSet(width * height);
  }

  /** The texture at this place; one that can't be read counts as see-through. */
  static SolidTexture at(Identifier location) {
    TextureHandle texture = Minecraft.getInstance().getTextureManager().getTexture(location);
    return KNOWN.computeIfAbsent(texture.textureView(), view -> load(location));
  }

  private static SolidTexture load(Identifier location) {
    Resource file = Minecraft.getInstance().getResourceManager().getResource(location).orElse(null);
    if (file == null) {
      return UNKNOWN;
    }
    try (InputStream in = file.open();
        NativeImage image = NativeImage.read(in)) {
      return of(image);
    } catch (IOException e) {
      return UNKNOWN;
    }
  }

  static SolidTexture of(NativeImage image) {
    SolidTexture texture = new SolidTexture(image.getWidth(), image.getHeight());
    for (int y = 0; y < texture.height; y++) {
      for (int x = 0; x < texture.width; x++) {
        texture.solid.set(y * texture.width + x, image.getPixel(x, y) >>> ALPHA_SHIFT == OPAQUE);
      }
    }
    return texture;
  }

  /** Whether no side of this box has a see-through pixel. */
  boolean covers(BoxShape box) {
    return this.covered.computeIfAbsent(box, b -> box.allSides(this::isSolid));
  }

  private boolean isSolid(float u0, float v0, float u1, float v1) {
    if (u0 < 0.0F || v0 < 0.0F || u1 > 1.0F || v1 > 1.0F || this.width == 0) {
      return false;
    }
    int left = (int) (u0 * this.width);
    int right = (int) Math.ceil(u1 * this.width);
    int bottom = (int) Math.ceil(v1 * this.height);
    for (int y = (int) (v0 * this.height); y < bottom; y++) {
      int row = y * this.width;
      if (this.solid.nextClearBit(row + left) < row + right) {
        return false;
      }
    }
    return true;
  }
}
