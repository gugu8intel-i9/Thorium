package dev.thorium.render;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The ways of drawing terrain that the tuner can choose between; which is fastest differs from one
 * graphics card to the next. Settings below 0 are not chosen yet.
 */
public record TerrainVariant(
    int mergeGap,
    boolean dummyAttribute,
    int sampling,
    boolean regions,
    int flat,
    int merge,
    int pieces) {
  static final int NORMAL_SAMPLING = 0;
  static final int NO_ANISOTROPY = 1;
  static final int SIMPLE_MIP = 2;
  static final int NEAREST_MIP = 3;
  private static final int UNSET = -1;
  private static final int DEFAULT_GAP = 256;
  static final TerrainVariant DEFAULT =
      new TerrainVariant(DEFAULT_GAP, false, NORMAL_SAMPLING, false, UNSET, UNSET, UNSET);

  TerrainVariant withMergeGap(int value) {
    return new TerrainVariant(
        value,
        this.dummyAttribute,
        this.sampling,
        this.regions,
        this.flat,
        this.merge,
        this.pieces);
  }

  TerrainVariant withDummyAttribute(boolean value) {
    return new TerrainVariant(
        this.mergeGap, value, this.sampling, this.regions, this.flat, this.merge, this.pieces);
  }

  TerrainVariant withSampling(int value) {
    return new TerrainVariant(
        this.mergeGap,
        this.dummyAttribute,
        value,
        this.regions,
        this.flat,
        this.merge,
        this.pieces);
  }

  TerrainVariant withRegions(boolean value) {
    return new TerrainVariant(
        this.mergeGap,
        this.dummyAttribute,
        this.sampling,
        value,
        this.flat,
        this.merge,
        this.pieces);
  }

  TerrainVariant withFlat(boolean value) {
    return new TerrainVariant(
        this.mergeGap,
        this.dummyAttribute,
        this.sampling,
        this.regions,
        value ? 1 : 0,
        this.merge,
        this.pieces);
  }

  TerrainVariant withMerge(boolean value) {
    return new TerrainVariant(
        this.mergeGap,
        this.dummyAttribute,
        this.sampling,
        this.regions,
        this.flat,
        value ? 1 : 0,
        this.pieces);
  }

  TerrainVariant withPieces(boolean value) {
    return new TerrainVariant(
        this.mergeGap,
        this.dummyAttribute,
        this.sampling,
        this.regions,
        this.flat,
        this.merge,
        value ? 1 : 0);
  }

  /** The same way of drawing, with what isn't chosen yet filled in for a tier. */
  TerrainVariant complete(DrawTier tier) {
    return this.withFlat(this.flatFor(tier)).withMerge(this.mergesFaces());
  }

  /**
   * Whether the macOS path draws each kind in pieces, handing each to the driver at once. Unless
   * chosen, only software renderers do.
   */
  boolean piecesFor(boolean softwareRenderer) {
    return this.pieces < 0 ? softwareRenderer : this.pieces == 1;
  }

  boolean mergesFaces() {
    return this.merge != 0;
  }

  boolean flatFor(DrawTier tier) {
    return tier != DrawTier.C && this.flat == 1;
  }

  /** For the config file, and read back by {@link #decode}. */
  String encode() {
    StringBuilder out = new StringBuilder("gap").append(this.mergeGap);
    out.append(" attr").append(this.dummyAttribute ? 1 : 0);
    out.append(" samp").append(this.sampling);
    out.append(" reg").append(this.regions ? 1 : 0);
    appendChosen(out, " flat", this.flat);
    appendChosen(out, " merge", this.merge);
    appendChosen(out, " pieces", this.pieces);
    return out.toString();
  }

  private static void appendChosen(StringBuilder out, String name, int value) {
    if (value >= 0) {
      out.append(name).append(value);
    }
  }

  static TerrainVariant decode(@Nullable String text) {
    TerrainVariant variant = DEFAULT;
    if (text == null || text.isBlank()) {
      return variant;
    }
    try {
      for (String part : text.trim().toLowerCase(Locale.ROOT).split("[\\s_]+", -1)) {
        int digits = part.replaceFirst("[-0-9].*", "").length();
        variant = variant.with(part.substring(0, digits), Integer.parseInt(part.substring(digits)));
      }
      return variant;
    } catch (NumberFormatException e) {
      return DEFAULT;
    }
  }

  private TerrainVariant with(String name, int value) {
    boolean on = value == 1;
    return switch (name) {
      case "gap" -> this.withMergeGap(value);
      case "attr" -> this.withDummyAttribute(on);
      case "samp" -> this.withSampling(Math.clamp(value, NORMAL_SAMPLING, NEAREST_MIP));
      case "reg" -> this.withRegions(on);
      case "flat" -> this.withFlat(on);
      case "merge" -> this.withMerge(on);
      case "pieces" -> this.withPieces(on);
      default -> this;
    };
  }

  /** In words, for F3 and the tuner's table. */
  public String describe() {
    String joining = this.mergeGap < 0 ? "near-to-far, unmerged" : "merge " + this.mergeGap;
    String draws = choice(this.flat, "flat draws", "per-range draws, " + joining, joining);
    String sample =
        switch (this.sampling) {
          case NO_ANISOTROPY -> "no anisotropy";
          case SIMPLE_MIP -> "simple mip";
          case NEAREST_MIP -> "nearest mip";
          default -> "normal sampling";
        };
    return choice(this.merge, "merged faces, ", "single faces, ", "")
        + draws
        + choice(this.pieces, ", in pieces", ", whole", "")
        + (this.regions ? ", regions, " : ", one batch, ")
        + sample
        + (this.dummyAttribute ? ", vertex array on" : "");
  }

  private static String choice(int value, String yes, String no, String unset) {
    if (value < 0) {
      return unset;
    }
    return value == 1 ? yes : no;
  }
}
