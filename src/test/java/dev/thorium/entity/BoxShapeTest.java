package dev.thorium.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart.Cube;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class BoxShapeTest {
  private static final float SIZE = 16.0F;
  private static final Vector3f IN_FRONT = new Vector3f(0.5F, 0.5F, -4.0F);
  private static final Vector3f BESIDE_AND_ABOVE = new Vector3f(4.0F, 4.0F, -4.0F);
  private static final Vector3f INSIDE = new Vector3f(0.5F, 0.5F, 0.5F);

  private static Cube cube(float depth, Set<Direction> faces) {
    return new Cube(0, 0, 0, 0, 0, SIZE, SIZE, depth, 0, 0, 0, false, 64, 64, faces);
  }

  private static BoxShape box(Matrix4f pose) {
    BoxShape box = new BoxShape(cube(SIZE, EnumSet.allOf(Direction.class)).polygons);
    box.place(pose);
    return box;
  }

  @Test
  void straightOnOnlyTheNearSideShows() {
    BoxShape box = box(new Matrix4f());

    assertEquals(5, Integer.bitCount(box.turnedAway(IN_FRONT)));
    assertEquals(5, Integer.bitCount(box.coveredByFront(IN_FRONT)));
  }

  @Test
  void cornerOnThreeSidesShow() {
    BoxShape box = box(new Matrix4f());

    assertEquals(3, Integer.bitCount(box.turnedAway(BESIDE_AND_ABOVE)));
    assertEquals(3, Integer.bitCount(box.coveredByFront(BESIDE_AND_ABOVE)));
  }

  @Test
  void fromInsideTwoSidedBoxesKeepEverySide() {
    BoxShape box = box(new Matrix4f());

    assertEquals(6, Integer.bitCount(box.turnedAway(INSIDE)));
    assertEquals(0, box.coveredByFront(INSIDE));
  }

  @Test
  void mirroredTwoSidedBoxesKeepTheirNearSides() {
    int plain = box(new Matrix4f()).coveredByFront(IN_FRONT);

    BoxShape mirrored = box(new Matrix4f().translate(1.0F, 0.0F, 0.0F).scale(-1.0F, 1.0F, 1.0F));

    assertEquals(plain, mirrored.coveredByFront(IN_FRONT));
  }

  @Test
  void flatAndOpenBoxesAreNotClosed() {
    Set<Direction> all = EnumSet.allOf(Direction.class);

    assertTrue(new BoxShape(cube(SIZE, all).polygons).isClosed());
    assertFalse(new BoxShape(cube(0.0F, all).polygons).isClosed());
    assertFalse(new BoxShape(cube(SIZE, EnumSet.of(Direction.UP)).polygons).isClosed());
  }

  @Test
  void swappedSidesAreNoticed() {
    Cube cube = cube(SIZE, EnumSet.allOf(Direction.class));
    BoxShape box = new BoxShape(cube.polygons);
    assertTrue(box.isOf(cube.polygons));

    cube.polygons[0] = cube.polygons[1];

    assertFalse(box.isOf(cube.polygons));
  }
}
