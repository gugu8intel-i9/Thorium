package dev.thorium.mesh;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.BakedQuad.MaterialInfo;
import net.minecraft.core.Direction;
import org.joml.Vector3fc;

/** Turns Minecraft's block models into the quads of {@link MeshInput}, once for each model. Used by one thread. */
final class ModelEncoder {
   private static final float EPS = 1.0E-4F;
   private static final float UV_EPS = 0.001F;
   private static final Direction[] DIRECTIONS = Direction.values();
   private static final int TRANSFORMS = 8;
   private static final int ALL_TRANSFORMS = (1 << TRANSFORMS) - 1;
   private static final int ALL_CORNERS = 0b1111;
   private final SpriteRegistry sprites;
   private final boolean ambientOcclusion;
   private final Reference2IntOpenHashMap<TextureAtlasSprite> spriteIds = new Reference2IntOpenHashMap<>();
   private final Map<BlockStateModelPart, Variant> single = new Reference2ObjectOpenHashMap<>();
   private final Map<BlockStateModelPart, Variant> singleEmissive = new Reference2ObjectOpenHashMap<>();
   private final Map<PartsKey, Variant> combined = new HashMap<>();

   ModelEncoder(SpriteRegistry sprites, boolean ambientOcclusion) {
      this.sprites = sprites;
      this.ambientOcclusion = ambientOcclusion;
      this.spriteIds.defaultReturnValue(-1);
   }

   /** A model ready for the kernels. */
   static final class Variant {
      private final IntBuilder quads = new IntBuilder();
      private final int[] slotTint = new int[MeshInput.TINT_SLOTS];
      private final Set<SpriteContents> animated = new ReferenceOpenHashSet<>(0);
      private int slots;
      private int stamp = -1;
      private int first;

      int[] quads() {
         return this.quads.data;
      }

      int quadInts() {
         return this.quads.size;
      }

      int quadCount() {
         return this.quads.size / MeshInput.QUAD_INTS;
      }

      int slots() {
         return this.slots;
      }

      int tintIndex(int slot) {
         return this.slotTint[slot];
      }

      Set<SpriteContents> animated() {
         return this.animated;
      }

      /** Where its quads are in the section's list; it is added once to each section, which {@code build} numbers. */
      int first() {
         return this.first;
      }

      boolean addedTo(int build) {
         return this.stamp == build;
      }

      void addTo(int build, int firstQuad) {
         this.stamp = build;
         this.first = firstQuad;
      }

      private int slot(int tintIndex) {
         for (int i = 0; i < this.slots; i++) {
            if (this.slotTint[i] == tintIndex) {
               return i;
            }
         }
         int slot = Math.min(this.slots, MeshInput.TINT_SLOTS - 1);
         this.slotTint[slot] = tintIndex;
         this.slots = slot + 1;
         return slot;
      }
   }

   Variant variant(List<BlockStateModelPart> parts, boolean emissive) {
      if (parts.size() == 1) {
         return (emissive ? this.singleEmissive : this.single).computeIfAbsent(parts.getFirst(), part -> this.encode(parts, emissive));
      }
      return this.combined.computeIfAbsent(new PartsKey(parts.toArray(BlockStateModelPart[]::new), emissive), key -> this.encode(parts, emissive));
   }

   int spriteId(TextureAtlasSprite sprite) {
      int id = this.spriteIds.getInt(sprite);
      if (id < 0) {
         id = this.sprites.id(sprite);
         this.spriteIds.put(sprite, id);
      }
      return id;
   }

   static void noteAnimated(TextureAtlasSprite sprite, Set<SpriteContents> into) {
      if (sprite.contents().isAnimated()) {
         into.add(sprite.contents());
      }
   }

   private Variant encode(List<BlockStateModelPart> parts, boolean emissive) {
      Variant variant = new Variant();
      for (BlockStateModelPart part : parts) {
         int smooth = this.ambientOcclusion && part.useAmbientOcclusion() && !emissive ? MeshInput.SMOOTH : 0;
         for (int side = 0; side <= MeshInput.NO_CULL; side++) {
            for (BakedQuad quad : part.getQuads(side == MeshInput.NO_CULL ? null : DIRECTIONS[side])) {
               this.encodeQuad(variant, quad, side, smooth);
               noteAnimated(quad.materialInfo().sprite(), variant.animated);
            }
         }
      }
      return variant;
   }

   private void encodeQuad(Variant variant, BakedQuad quad, int cull, int smooth) {
      MaterialInfo material = quad.materialInfo();
      int dir = quad.direction().ordinal();
      boolean tinted = material.isTinted() && material.tintIndex() >= 0;
      IntBuilder out = variant.quads;
      int end = out.size + MeshInput.QUAD_INTS;
      out.add(cull);
      out.add(dir);
      out.add(material.layer().ordinal());
      out.add(
         smooth
            | (aligned(quad, Dir.axis(dir)) ? MeshInput.ALIGNED : 0)
            | (material.shadeDirectionOverride() != Direction.UP ? MeshInput.SHADED : 0)
            | (tinted ? MeshInput.TINTED : 0)
      );
      out.add(tinted ? variant.slot(material.tintIndex()) : 0);
      out.add(this.spriteId(material.sprite()));
      out.add(transform(quad, material.sprite(), dir));
      out.add(material.lightEmission());
      out.add(Float.floatToRawIntBits(quad.position(0).get(Dir.axis(dir))));
      for (int k = 0; k < CornerLighting.CORNERS; k++) {
         Vector3fc corner = quad.position(k);
         out.add(Float.floatToRawIntBits(corner.x()));
         out.add(Float.floatToRawIntBits(corner.y()));
         out.add(Float.floatToRawIntBits(corner.z()));
      }
      for (int k = 0; k < CornerLighting.CORNERS; k++) {
         out.add(Float.floatToRawIntBits(UVPair.unpackU(quad.packedUV(k))));
         out.add(Float.floatToRawIntBits(UVPair.unpackV(quad.packedUV(k))));
      }
      while (out.size < end) {
         out.add(0);
      }
   }

   private static boolean aligned(BakedQuad quad, int axis) {
      for (int k = 1; k < CornerLighting.CORNERS; k++) {
         if (Math.abs(quad.position(k).get(axis) - quad.position(0).get(axis)) > EPS) {
            return false;
         }
      }
      return true;
   }

   /** Which of the eight ways to turn or mirror the whole texture this quad uses, or -1 if it isn't a whole block face. */
   private static int transform(BakedQuad quad, TextureAtlasSprite sprite, int dir) {
      int corners = 0;
      int transforms = ALL_TRANSFORMS;
      for (int k = 0; k < CornerLighting.CORNERS; k++) {
         int corner = corner(quad.position(k), dir);
         if (corner < 0) {
            return -1;
         }
         corners |= 1 << corner;
         transforms &= matching(quad, k, sprite, dir);
      }
      return corners == ALL_CORNERS && transforms != 0 ? Integer.numberOfTrailingZeros(transforms) : -1;
   }

   private static int corner(Vector3fc at, int dir) {
      float u = at.get(Dir.along(Dir.U[dir]));
      float v = at.get(Dir.along(Dir.V[dir]));
      boolean u1 = Math.abs(u - 1.0F) < EPS;
      boolean v1 = Math.abs(v - 1.0F) < EPS;
      if (!u1 && Math.abs(u) > EPS || !v1 && Math.abs(v) > EPS) {
         return -1;
      }
      return (u1 ? 1 : 0) | (v1 ? 2 : 0);
   }

   private static int matching(BakedQuad quad, int k, TextureAtlasSprite sprite, int dir) {
      Vector3fc at = quad.position(k);
      float u = (UVPair.unpackU(quad.packedUV(k)) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
      float v = (UVPair.unpackV(quad.packedUV(k)) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
      float s = QuadFormat.canonicalS(dir, at.x(), at.y(), at.z());
      float t = QuadFormat.canonicalT(dir, at.x(), at.y(), at.z());
      int found = 0;
      for (int i = 0; i < TRANSFORMS; i++) {
         if (!(Math.abs(QuadFormat.transformU(i, s, t) - u) > UV_EPS) && !(Math.abs(QuadFormat.transformV(i, s, t) - v) > UV_EPS)) {
            found |= 1 << i;
         }
      }
      return found;
   }

   /** Parts have no equality of their own, and are the same objects each time. */
   private record PartsKey(BlockStateModelPart[] parts, boolean emissive) {
      @Override
      public int hashCode() {
         int hash = Boolean.hashCode(this.emissive);
         for (BlockStateModelPart part : this.parts) {
            hash = hash * 31 + System.identityHashCode(part);
         }
         return hash;
      }

      @Override
      public boolean equals(Object o) {
         return o instanceof PartsKey other
            && other.emissive == this.emissive
            && Arrays.equals(other.parts, this.parts, (a, b) -> a == b ? 0 : 1);
      }
   }
}
