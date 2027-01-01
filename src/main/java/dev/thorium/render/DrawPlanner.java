package dev.thorium.render;

import dev.thorium.config.ThoriumConfig;
import dev.thorium.mesh.MeshBounds;
import dev.thorium.mesh.ThoriumMesh;
import dev.thorium.world.ThoriumSection;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Chooses what to draw of the sections in view, and lists the draws for it. */
final class DrawPlanner {
  private static final int SECTION_SIZE = 16;
  private static final int HALF = 8;
  final DrawCommands commands = new DrawCommands();
  private final List<ThoriumSection> drawn = new ArrayList<>();

  /** How the draws are put together, which depends on the tier and on what the tuner found. */
  record Style(int joinGap, boolean exactEnds, boolean regions) {}

  private Style style;
  private Vec3 camera = Vec3.ZERO;
  private float fogEdge = Float.MAX_VALUE;
  private float fogEnvironment = Float.MAX_VALUE;
  private int groupsSkipped;
  private int translucentMissing;

  /** Where fog is complete. Past it a pixel is exactly the sky, so nothing there needs drawing. */
  void setFogEnds(float edge, float environment) {
    this.fogEdge = edge;
    this.fogEnvironment = environment;
  }

  int groupsSkipped() {
    return this.groupsSkipped;
  }

  int translucentMissing() {
    return this.translucentMissing;
  }

  /** Lists all draws, or only the see-through ones when the graphics card lists the others. */
  void plan(List<ThoriumSection> visible, Vec3 position, Style drawStyle, boolean onlyTranslucent) {
    this.style = drawStyle;
    this.camera = position;
    this.groupsSkipped = 0;
    this.translucentMissing = 0;
    this.commands.clear(drawStyle.joinGap);
    this.chooseSections(visible, onlyTranslucent);
    if (!onlyTranslucent) {
      Collection<List<ThoriumSection>> regions =
          drawStyle.regions ? Regions.group(this.drawn) : List.of(this.drawn);
      for (int kind = 0; kind < Kind.TRANSLUCENT; kind++) {
        this.commands.begin(kind);
        for (List<ThoriumSection> region : regions) {
          this.addRegion(region, kind);
          this.commands.endSegment();
        }
        this.commands.end();
      }
    }
    this.addTranslucent();
  }

  private void chooseSections(List<ThoriumSection> visible, boolean culledLater) {
    this.drawn.clear();
    SpriteAnimation.nextFrame();
    for (ThoriumSection section : visible) {
      boolean hidden = !culledLater && (section.cullMask & ThoriumSection.HIDDEN) != 0L;
      if (section.hasGeometry() && !hidden && !this.lostInFog(section)) {
        this.drawn.add(section);
        SpriteAnimation.see(section.animated);
      }
    }
  }

  private boolean lostInFog(ThoriumSection section) {
    double x = beyond(section.minBlockX(), this.camera.x);
    double y = beyond(section.minBlockY(), this.camera.y);
    double z = beyond(section.minBlockZ(), this.camera.z);
    double flat = Math.sqrt(x * x + z * z);
    return Math.max(flat, y) > this.fogEdge || Math.sqrt(flat * flat + y * y) > this.fogEnvironment;
  }

  /** How far a position is outside the section along one axis. */
  private static double beyond(int min, double position) {
    return Math.max(Math.max(min - position, position - min - SECTION_SIZE), 0.0);
  }

  private void addRegion(List<ThoriumSection> region, int kind) {
    if (Kind.isGrid(kind)) {
      boolean faceCulling = ThoriumConfig.get().faceCulling;
      for (ThoriumSection section : region) {
        this.addGrid(section, kind, faceCulling ? section.cullMask : ThoriumSection.ALL_GROUPS);
      }
      return;
    }
    // Small plants cost a lot to draw and are barely visible far away.
    int detail = kind == Kind.FREE_CUTOUT ? ThoriumConfig.get().detailDistance : 0;
    double farthest = detail <= 0 ? Double.MAX_VALUE : (double) (detail + HALF) * (detail + HALF);
    for (ThoriumSection section : region) {
      if (section.kindOffset[kind] >= 0L && this.distance(section) <= farthest) {
        long start = section.kindOffset[kind] / Kind.UNITS_PER_FREE_QUAD;
        this.commands.add(start, start + section.kindDataUnits[kind] / Kind.UNITS_PER_FREE_QUAD);
      }
    }
  }

  private double distance(ThoriumSection section) {
    return this.camera.distanceToSqr(
        section.minBlockX() + HALF, section.minBlockY() + HALF, section.minBlockZ() + HALF);
  }

  /** Adds the groups of faces in the mask, as few ranges as that takes. */
  private void addGrid(ThoriumSection section, int layer, long mask) {
    long start = section.kindOffset[layer];
    if (start < 0L) {
      return;
    }
    long cursor = start;
    long runStart = -1L;
    for (int group = 0; group < MeshBounds.GROUPS; group++) {
      int count = section.gridGroupCounts[layer][group];
      if (count == 0) {
        continue;
      }
      boolean shown = (mask & 1L << group) != 0L;
      if (!shown) {
        this.groupsSkipped++;
        if (runStart >= 0L) {
          this.commands.add(runStart, cursor);
        }
        runStart = -1L;
      } else if (runStart < 0L) {
        runStart = cursor;
      }
      cursor += count;
    }
    if (runStart >= 0L) {
      this.commands.add(runStart, this.end(section, layer, cursor));
    }
  }

  /** The end of a page holds hidden quads, worth drawing only where it joins two draws into one. */
  private long end(ThoriumSection section, int layer, long cursor) {
    boolean whole = cursor == section.kindOffset[layer] + section.kindDataUnits[layer];
    return whole && !this.style.exactEnds
        ? section.kindOffset[layer] + section.kindUnits[layer]
        : cursor;
  }

  private void addTranslucent() {
    this.commands.begin(Kind.TRANSLUCENT);
    for (ThoriumSection section : this.drawn.reversed()) {
      if (section.freeQuads[ThoriumMesh.TRANSLUCENT] == 0) {
        continue;
      }
      if (section.indexOffset < 0L) {
        this.translucentMissing++;
      } else {
        long firstQuad = section.kindOffset[Kind.TRANSLUCENT] / Kind.UNITS_PER_FREE_QUAD;
        this.commands.addSorted(section.indexCount, section.indexOffset, firstQuad);
      }
    }
    this.commands.end();
  }
}
