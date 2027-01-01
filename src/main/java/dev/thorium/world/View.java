package dev.thorium.world;

import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;

/** Where the player looks from, the section that is in, and how many chunks away they see. */
record View(Vec3 camera, int x, int y, int z, int distance) {
  private static final double HALF = 8.0;
  private static final double CHUNK = 16.0;

  static View of(Vec3 camera, int distance) {
    return new View(
        camera,
        SectionPos.blockToSectionCoord(camera.x),
        SectionPos.blockToSectionCoord(camera.y),
        SectionPos.blockToSectionCoord(camera.z),
        distance);
  }

  int distanceSqr(ThoriumSection section) {
    int dx = section.chunkX - this.x;
    int dy = section.sectionY - this.y;
    int dz = section.chunkZ - this.z;
    return dx * dx + dy * dy + dz * dz;
  }

  /**
   * One more than the view, because that ring has to be loaded for the last visible one to be
   * built.
   */
  boolean inRange(ThoriumSection section) {
    return Math.abs(section.chunkX - this.x) <= this.distance + 1
        && Math.abs(section.chunkZ - this.z) <= this.distance + 1;
  }

  /** Whether any of it is near enough to show through the fog at the edge of the view. */
  boolean insideFog(ThoriumSection section) {
    double dx = Math.max(0.0, Math.abs(section.minBlockX() + HALF - this.camera.x) - HALF);
    double dz = Math.max(0.0, Math.abs(section.minBlockZ() + HALF - this.camera.z) - HALF);
    double end = this.distance * CHUNK;
    return dx * dx + dz * dz < end * end;
  }
}
