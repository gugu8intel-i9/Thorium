package dev.thorium.entity;

import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart.Polygon;
import net.minecraft.client.model.geom.ModelPart.Vertex;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * One box of a mob model. Its corners are placed once each, not once per side they belong to, and
 * the sides that can't be seen are left out. For the render thread only.
 */
public final class BoxShape {
  private static final int SIDES = 6;
  private static final int SIDE_CORNERS = 4;
  private static final int CORNERS = 8;

  /** Sides this close to edge-on (squared sine of the angle) are always drawn. */
  private static final float EDGE_ON = 1.0E-8F;

  private final Polygon[] sides;
  private final List<Vector3f> corners = new ArrayList<>(CORNERS);
  private final Vector3f[] placed;

  /** For each corner of each side, where it is in {@link #placed}. */
  private final Vector3f[] used;

  private final Vector3f center = new Vector3f();
  private final Vector3f normal = new Vector3f();
  private final Vector3f across = new Vector3f();
  private final Vector3f toEye = new Vector3f();

  /** How the whole box is lit and coloured. */
  public record Tint(int light, int overlay, int color) {}

  /** The sides of a box as Minecraft made them. */
  public BoxShape(Polygon... sides) {
    this.sides = sides.clone();
    List<Vector3f> places = new ArrayList<>(CORNERS);
    List<Vector3f> uses = new ArrayList<>(SIDES * SIDE_CORNERS);
    for (Polygon side : sides) {
      for (Vertex vertex : side.vertices()) {
        Vector3f corner = new Vector3f(vertex.worldX(), vertex.worldY(), vertex.worldZ());
        int known = this.corners.indexOf(corner);
        if (known < 0) {
          known = this.corners.size();
          this.corners.add(corner);
          places.add(new Vector3f());
        }
        uses.add(places.get(known));
      }
    }
    this.placed = places.toArray(Vector3f[]::new);
    this.used = uses.toArray(Vector3f[]::new);
  }

  /** Whether this is still the shape of these sides; other mods may swap them. */
  public boolean isOf(Polygon... now) {
    return Arrays.equals(this.sides, now);
  }

  /** Whether every side is a quad, so this class can draw it. */
  boolean isPlain() {
    return this.used.length == this.sides.length * SIDE_CORNERS && this.sides.length <= SIDES;
  }

  /** Whether the sides enclose a space, so those facing away are behind those facing you. */
  boolean isClosed() {
    return this.sides.length == SIDES && this.placed.length == CORNERS;
  }

  /** Puts the box where the model is. */
  void place(Matrix4fc pose) {
    this.center.zero();
    for (int i = 0; i < this.placed.length; i++) {
      pose.transformPosition(this.corners.get(i), this.placed[i]);
      this.center.add(this.placed[i]);
    }
    this.center.div(this.placed.length);
  }

  /** The sides the graphics card would throw away itself, one bit each. */
  int turnedAway(Vector3fc eye) {
    int hidden = 0;
    for (int side = 0; side < this.sides.length; side++) {
      this.findNormal(side);
      hidden |= this.isBehind(side, eye) ? 1 << side : 0;
    }
    return hidden;
  }

  /** The sides behind the rest of a closed box, one bit each; none from inside it. */
  int coveredByFront(Vector3fc eye) {
    int hidden = 0;
    for (int side = 0; side < this.sides.length; side++) {
      this.findNormal(side);
      // Mirrored models have their sides wound the wrong way round, so the centre decides.
      float outward = this.normal.dot(this.across.set(this.corner(side, 0)).sub(this.center));
      if (outward < 0.0F) {
        this.normal.negate();
      }
      hidden |= outward != 0.0F && this.isBehind(side, eye) ? 1 << side : 0;
    }
    return hidden == (1 << this.sides.length) - 1 ? 0 : hidden;
  }

  private Vector3f corner(int side, int corner) {
    return this.used[side * SIDE_CORNERS + corner];
  }

  private void findNormal(int side) {
    this.corner(side, 2).sub(this.corner(side, 0), this.normal);
    this.corner(side, 3).sub(this.corner(side, 1), this.across);
    this.normal.cross(this.across);
  }

  private boolean isBehind(int side, Vector3fc eye) {
    eye.sub(this.corner(side, 0), this.toEye);
    float facing = this.normal.dot(this.toEye);
    return facing < 0.0F
        && facing * facing > EDGE_ON * this.normal.lengthSquared() * this.toEye.lengthSquared();
  }

  /** Writes the sides that aren't hidden, just as Minecraft would. */
  void write(Pose pose, VertexConsumer to, Tint tint, int hidden) {
    for (int side = 0; side < this.sides.length; side++) {
      if ((hidden >> side & 1) == 0) {
        pose.transformNormal(this.sides[side].normal(), this.normal);
        this.writeSide(side, to, tint);
      }
    }
  }

  private void writeSide(int side, VertexConsumer to, Tint tint) {
    Vertex[] vertices = this.sides[side].vertices();
    for (int i = 0; i < SIDE_CORNERS; i++) {
      Vector3f at = this.corner(side, i);
      Vertex vertex = vertices[i];
      to.addVertex(
          at.x,
          at.y,
          at.z,
          tint.color,
          vertex.u(),
          vertex.v(),
          tint.overlay,
          tint.light,
          this.normal.x,
          this.normal.y,
          this.normal.z);
    }
  }

  /** The part of the texture each side shows. */
  boolean allSides(SidePart check) {
    for (Polygon side : this.sides) {
      Vertex[] v = side.vertices();
      if (!check.test(
          Math.min(v[0].u(), v[2].u()),
          Math.min(v[0].v(), v[2].v()),
          Math.max(v[0].u(), v[2].u()),
          Math.max(v[0].v(), v[2].v()))) {
        return false;
      }
    }
    return true;
  }

  /** Something asked about the part of a texture from (u0, v0) to (u1, v1). */
  @FunctionalInterface
  interface SidePart {
    boolean test(float u0, float v0, float u1, float v1);
  }
}
