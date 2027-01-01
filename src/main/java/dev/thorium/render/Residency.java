package dev.thorium.render;

import dev.thorium.world.ThoriumSection;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.world.phys.Vec3;

/** Which sections are on the graphics card, and which to take off it when it is full. */
final class Residency {
  private static final double HALF = 8.0;
  private final Set<ThoriumSection> resident = new ReferenceOpenHashSet<>();
  private Vec3 camera = Vec3.ZERO;
  private int frame;

  void beginFrame(Collection<ThoriumSection> visible, Vec3 position) {
    this.camera = position;
    this.frame++;
    for (ThoriumSection section : visible) {
      section.residencyFrame = this.frame;
    }
  }

  void add(ThoriumSection section) {
    this.resident.add(section);
  }

  void remove(ThoriumSection section) {
    this.resident.remove(section);
  }

  /**
   * The farthest sections out of view that hold this kind of face, enough of them to free that many
   * bytes if there are.
   */
  List<ThoriumSection> victims(int kind, long bytes) {
    List<ThoriumSection> farthest =
        this.resident.stream()
            .filter(
                section -> section.residencyFrame != this.frame && section.kindUnits[kind] != 0L)
            .sorted(Comparator.comparingDouble(this::distance).reversed())
            .toList();
    long freed = 0L;
    int count = 0;
    while (count < farthest.size() && freed < bytes) {
      freed += farthest.get(count).ramBytes;
      count++;
    }
    return farthest.subList(0, count);
  }

  private double distance(ThoriumSection section) {
    return this.camera.distanceToSqr(
        section.minBlockX() + HALF, section.minBlockY() + HALF, section.minBlockZ() + HALF);
  }
}
