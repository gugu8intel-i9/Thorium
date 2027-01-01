package dev.thorium.mesh;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

public final class SpriteRegistry {
   private final Reference2IntOpenHashMap<TextureAtlasSprite> ids = new Reference2IntOpenHashMap<>();
   private final List<TextureAtlasSprite> sprites = new ArrayList<>();
   private volatile int version;

   public SpriteRegistry() {
      this.ids.defaultReturnValue(-1);
   }

   public int id(TextureAtlasSprite sprite) {
      synchronized (this) {
         int id = this.ids.getInt(sprite);
         if (id < 0) {
            id = this.sprites.size();
            this.sprites.add(sprite);
            this.ids.put(sprite, id);
            this.version++;
         }

         return id;
      }
   }

   public int version() {
      return this.version;
   }

   public synchronized float[] snapshotRects() {
      float[] rects = new float[this.sprites.size() * 4];

      for (int i = 0; i < this.sprites.size(); i++) {
         TextureAtlasSprite sprite = this.sprites.get(i);
         rects[i * 4] = sprite.getU0();
         rects[i * 4 + 1] = sprite.getV0();
         rects[i * 4 + 2] = sprite.getU1();
         rects[i * 4 + 3] = sprite.getV1();
      }

      return rects;
   }
}
