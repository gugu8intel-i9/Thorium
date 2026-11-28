package dev.thorium.entity;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart.Cube;
import net.minecraft.client.model.geom.ModelPart.Polygon;
import net.minecraft.client.model.geom.ModelPart.Vertex;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.jspecify.annotations.Nullable;

public final class TextureOpacity {
   public static final TextureOpacity CULLED = new TextureOpacity(0, 0, null);
   private static final int MAX_SIZE = 1024;
   private static final Map<AbstractTexture, TextureOpacity> CACHE = new WeakHashMap<>();
   private static final TextureOpacity UNKNOWN = new TextureOpacity(0, 0, null);
   final int width;
   final int height;
   @Nullable
   private final long[] opaque;

   private TextureOpacity(int width, int height, @Nullable long[] opaque) {
      this.width = width;
      this.height = height;
      this.opaque = opaque;
   }

   @Nullable
   static TextureOpacity of(Identifier location) {
      AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(location);
      TextureOpacity cached = CACHE.get(texture);
      if (cached == null) {
         cached = load(location, texture);
         CACHE.put(texture, cached);
      }

      return cached == UNKNOWN ? null : cached;
   }

   private static TextureOpacity load(Identifier location, AbstractTexture texture) {
      try {
         if (texture instanceof DynamicTexture dynamic) {
            NativeImage pixels = dynamic.getPixels();
            return pixels == null ? UNKNOWN : read(pixels);
         } else {
            Resource resource = (Resource)Minecraft.getInstance().getResourceManager().getResource(location).orElse(null);
            if (resource == null) {
               return UNKNOWN;
            } else {
               TextureOpacity var5;
               try (InputStream in = resource.open()) {
                  NativeImage image = NativeImage.read(in);

                  try {
                     var5 = read(image);
                  } catch (Throwable var9) {
                     if (image != null) {
                        try {
                           image.close();
                        } catch (Throwable var8) {
                           var9.addSuppressed(var8);
                        }
                     }

                     throw var9;
                  }

                  if (image != null) {
                     image.close();
                  }
               }

               return var5;
            }
         }
      } catch (Throwable var11) {
         return UNKNOWN;
      }
   }

   private static TextureOpacity read(NativeImage image) {
      int w = image.getWidth();
      int h = image.getHeight();
      if (w > 0 && h > 0 && w <= 1024 && h <= 1024) {
         long[] bits = new long[w * h + 63 >> 6];
         boolean alpha = image.format().hasAlpha();

         for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
               if (!alpha || image.getPixel(x, y) >>> 24 == 255) {
                  int i = y * w + x;
                  bits[i >> 6] = bits[i >> 6] | 1L << i;
               }
            }
         }

         return new TextureOpacity(w, h, bits);
      } else {
         return UNKNOWN;
      }
   }

   boolean covers(Cube cube) {
      if (this.opaque == null) {
         return false;
      } else {
         for (Polygon polygon : cube.polygons) {
            float u0 = Float.POSITIVE_INFINITY;
            float v0 = Float.POSITIVE_INFINITY;
            float u1 = Float.NEGATIVE_INFINITY;
            float v1 = Float.NEGATIVE_INFINITY;

            for (Vertex vertex : polygon.vertices()) {
               u0 = Math.min(u0, vertex.u());
               v0 = Math.min(v0, vertex.v());
               u1 = Math.max(u1, vertex.u());
               v1 = Math.max(v1, vertex.v());
            }

            if (!(u0 >= 0.0F) || !(v0 >= 0.0F) || !(u1 <= 1.0F) || !(v1 <= 1.0F)) {
               return false;
            }

            int x0 = (int)Math.floor(u0 * this.width);
            int y0 = (int)Math.floor(v0 * this.height);
            int x1 = Math.max(x0 + 1, (int)Math.ceil(u1 * this.width));
            int y1 = Math.max(y0 + 1, (int)Math.ceil(v1 * this.height));
            x1 = Math.min(x1, this.width);
            y1 = Math.min(y1, this.height);

            for (int y = y0; y < y1; y++) {
               for (int x = x0; x < x1; x++) {
                  int i = y * this.width + x;
                  if ((this.opaque[i >> 6] & 1L << i) == 0L) {
                     return false;
                  }
               }
            }
         }

         return true;
      }
   }
}
