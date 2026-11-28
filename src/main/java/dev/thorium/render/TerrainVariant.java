package dev.thorium.render;

import java.util.Locale;

public record TerrainVariant(int mergeGap, boolean dummyAttribute, int sampling, boolean regions, int flat, int merge) {
   public static final TerrainVariant DEFAULT = new TerrainVariant(256, false, 0, false, -1, -1);

   public TerrainVariant withMergeGap(int value) {
      return new TerrainVariant(value, this.dummyAttribute, this.sampling, this.regions, this.flat, this.merge);
   }

   public TerrainVariant withDummyAttribute(boolean value) {
      return new TerrainVariant(this.mergeGap, value, this.sampling, this.regions, this.flat, this.merge);
   }

   public TerrainVariant withSampling(int value) {
      return new TerrainVariant(this.mergeGap, this.dummyAttribute, value, this.regions, this.flat, this.merge);
   }

   public TerrainVariant withRegions(boolean value) {
      return new TerrainVariant(this.mergeGap, this.dummyAttribute, this.sampling, value, this.flat, this.merge);
   }

   public TerrainVariant withFlat(boolean value) {
      return new TerrainVariant(this.mergeGap, this.dummyAttribute, this.sampling, this.regions, value ? 1 : 0, this.merge);
   }

   public TerrainVariant withMerge(boolean value) {
      return new TerrainVariant(this.mergeGap, this.dummyAttribute, this.sampling, this.regions, this.flat, value ? 1 : 0);
   }

   public boolean mergeFor(TerrainPipeline.Tier tier) {
      return tier != TerrainPipeline.Tier.C && (this.merge < 0 || this.merge == 1);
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
         + (this.merge < 0 ? "" : " merge" + this.merge);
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
                  v = v.withSampling(Math.clamp((long)Integer.parseInt(part.substring(4)), 0, 2));
               } else if (part.startsWith("reg")) {
                  v = v.withRegions(part.endsWith("1"));
               } else if (part.startsWith("merge")) {
                  v = v.withMerge(part.endsWith("1"));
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
         default -> "normal sampling";
      };
      String draws = this.flat == 1 ? "flat draws" : (this.flat == 0 ? "per-range draws, " : "") + merge;
      String faces = this.merge == 0 ? "single faces, " : (this.merge == 1 ? "merged faces, " : "");
      return faces + draws + ", " + (this.regions ? "regions" : "one batch") + ", " + sample + (this.dummyAttribute ? ", vertex array on" : "");
   }

   @Override
   public String toString() {
      return this.encode();
   }
}
