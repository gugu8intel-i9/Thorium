package dev.thorium.world;

import dev.thorium.mesh.BitVisGraph;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.SectionPos;
import org.joml.FrustumIntersection;

/**
 * Finds the sections in view, near to far, by going from one to the next through the sides that can
 * see each other.
 */
final class SectionGraph {
  private static final int FIRST_SECTIONS = 8192;
  private static int visibleStamp;
  private final List<ThoriumSection> visible = new ArrayList<>(FIRST_SECTIONS);
  private final FrustumIntersection frustum = new FrustumIntersection();
  private int frame;

  /** What {@link ThoriumSection#seenStamp} is for those in the latest view. */
  static int lastStamp() {
    return visibleStamp;
  }

  List<ThoriumSection> visible() {
    return this.visible;
  }

  void update(SectionManager manager, Look look) {
    View view = look.view();
    ThoriumSection start = manager.sections().get(view.x(), view.y(), view.z());
    NativeGraph nativeGraph = manager.nativeGraph();
    if (start == null) {
      this.listAll(manager.sections(), look);
    } else if (nativeGraph != null && start.nativeSlot >= 0) {
      this.visible.clear();
      nativeGraph.walk(start, look, this.visible);
    } else {
      this.walk(start, look);
    }
    visibleStamp++;
    for (ThoriumSection section : this.visible) {
      section.seenStamp = visibleStamp;
    }
  }

  /** From above or below the world: everything in view. */
  private void listAll(SectionMap sections, Look look) {
    this.visible.clear();
    this.frustum.set(look.viewProjection(), false);
    for (ThoriumSection section : sections.all()) {
      if (this.inView(section, look.view())) {
        this.visible.add(section);
      }
    }
    this.visible.sort(Comparator.comparingInt(look.view()::distanceSqr));
  }

  /** The Java version of {@link NativeGraph#walk}. */
  void walk(ThoriumSection start, Look look) {
    this.frame++;
    this.visible.clear();
    this.frustum.set(look.viewProjection(), false);
    start.visitedFrame = this.frame;
    start.travelDirs = 0;
    start.entryFace = -1;
    this.visible.add(start);
    int next = 0;
    while (next < this.visible.size()) {
      this.visitNeighbors(this.visible.get(next), look);
      next++;
    }
  }

  private void visitNeighbors(ThoriumSection section, Look look) {
    for (int out = 0; out < section.neighbors.length; out++) {
      ThoriumSection next = section.neighbors[out];
      if (next != null
          && next.visitedFrame != this.frame
          && leads(section, out, look.caveCulling())
          && this.inView(next, look.view())) {
        next.visitedFrame = this.frame;
        next.entryFace = out ^ 1;
        next.travelDirs = section.travelDirs | 1 << out;
        this.visible.add(next);
      }
    }
  }

  /** Never back the way it came, and only through sides that can see each other. */
  private static boolean leads(ThoriumSection section, int out, boolean caveCulling) {
    return (section.travelDirs & 1 << (out ^ 1)) == 0
        && (!caveCulling
            || section.entryFace < 0
            || BitVisGraph.connected(section.visibility, section.entryFace, out));
  }

  private boolean inView(ThoriumSection section, View view) {
    int dx = section.chunkX - view.x();
    int dz = section.chunkZ - view.z();
    int reach = view.distance() + 1;
    if (dx * dx + dz * dz > reach * reach) {
      return false;
    }
    float x = (float) (section.minBlockX() - view.camera().x);
    float y = (float) (section.minBlockY() - view.camera().y);
    float z = (float) (section.minBlockZ() - view.camera().z);
    float size = SectionPos.SECTION_SIZE;
    return this.frustum.testAab(x, y, z, x + size, y + size, z + size);
  }
}
