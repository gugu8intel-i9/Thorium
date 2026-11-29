package dev.thorium.render;

import java.util.Locale;

public record TerrainVariant(int mergeGap, boolean dummyAttribute, int sampling, boolean regions, int flat, int merge, int pieces) {
   public static final TerrainVariant DEFAULT = new TerrainVariant(256, false, 0, false, -1, -1, -1);

   public TerrainVariant withMergeGap(int value) {
      return new TerrainVariant(value, this.dummyAttribute, this.sampling, this.regions, this.flat, this.merge, this.pieces);
   }

   public TerrainVariant withDummyAttribute(boolean value) {
      return new TerrainVariant(this.mergeGap, value, this.sampling, this.regions, this.flat, this.merge, this.pieces);
   }

   public TerrainVariant withSampling(int value) {
      return new TerrainVariant(this.mergeGap, this.dummyAttribute, value, this.regions, this.flat, this.merge, this.pieces);
   }

   public TerrainVariant withRegions(boolean value) {
      return new TerrainVariant(this.mergeGap, this.dummyAttribute, this.sampling, value, this.flat, this.merge, this.pieces);
   }

   public TerrainVariant withFlat(boolean value) {
      return new TerrainVariant(this.mergeGap, this.dummyAttribute, this.sampling, this.regions, value ? 1 : 0, this.merge, this.pieces);
   }

   public TerrainVariant withMerge(boolean value) {
      return new TerrainVariant(this.mergeGap, this.dummyAttribute, this.sampling, this.regions, this.flat, value ? 1 : 0, this.pieces);
   }

   public TerrainVariant withPieces(boolean value) {
      return new TerrainVariant(this.mergeGap, this.dummyAttribute, this.sampling, this.regions, this.flat, this.merge, value ? 1 : 0);
   }

   /** macOS path: draw each kind in pieces, each handed to the driver at once (unset: only for software renderers). */
   public boolean piecesFor(boolean softwareRenderer) {
      return this.pieces < 0 ? softwareRenderer : this.pieces == 1;
   }

   public boolean mergeFor(TerrainPipeline.Tier tier) {
      return this.merge < 0 || this.merge == 1;
   }

   public boolean flatFor(TerrainPipeline.Tier tier) {
      return tier != TerrainPipeline.Tier.C && this.flat == 1;
   }

   public String encode() {
      return "gap"
         + this.mergeGap
         + " attr"
         + (this.dummyAttribute ? 1 : 0)
         + " samp"
         + this.sampling
         + " reg"
         + (this.regions ? 1 : 0)
         + (this.flat < 0 ? "" : " flat" + this.flat)
         + (this.merge < 0 ? "" : " merge" + this.merge)
         + (this.pieces < 0 ? "" : " pieces" + this.pieces);
   }

   public static TerrainVariant decode(String text) {
      if (text != null && !text.isBlank()) {
         TerrainVariant v = DEFAULT;

         try {
            for (String part : text.trim().toLowerCase(Locale.ROOT).split("[\\s_]+")) {
               if (part.startsWith("gap")) {
                  v = v.withMergeGap(Integer.parseInt(part.substring(3)));
               } else if (part.startsWith("attr")) {
                  v = v.withDummyAttribute(part.endsWith("1"));
               } else if (part.startsWith("samp")) {
                  v = v.withSampling(Math.clamp((long)Integer.parseInt(part.substring(4)), 0, 3));
               } else if (part.startsWith("reg")) {
                  v = v.withRegions(part.endsWith("1"));
               } else if (part.startsWith("merge")) {
                  v = v.withMerge(part.endsWith("1"));
               } else if (part.startsWith("pieces")) {
                  v = v.withPieces(part.endsWith("1"));
               } else if (part.startsWith("flat")) {
                  v = v.withFlat(part.endsWith("1"));
               }
            }

            return v;
         } catch (NumberFormatException var6) {
            return DEFAULT;
         }
      } else {
         return DEFAULT;
      }
   }

   public String describe() {
      String merge = this.mergeGap < 0 ? "near-to-far, unmerged" : "merge " + this.mergeGap;

      String sample = switch (this.sampling) {
         case 1 -> "no anisotropy";
         case 2 -> "simple mip";
         case 3 -> "nearest mip";
         default -> "normal sampling";
      };
      String draws = this.flat == 1 ? "flat draws" : (this.flat == 0 ? "per-range draws, " : "") + merge;
      String faces = this.merge == 0 ? "single faces, " : (this.merge == 1 ? "merged faces, " : "");
      String pieces = this.pieces == 1 ? ", in pieces" : (this.pieces == 0 ? ", whole" : "");
      return faces + draws + pieces + ", " + (this.regions ? "regions" : "one batch") + ", " + sample + (this.dummyAttribute ? ", vertex array on" : "");
   }

   @Override
   public String toString() {
      return this.encode();
   }
}
