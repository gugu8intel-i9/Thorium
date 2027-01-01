package dev.thorium.cull;

import dev.thorium.nativebridge.NativeCore;
import java.util.Arrays;
import java.util.Random;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/** Checks that the Rust culling gives the same results as the Java one. */
public final class CullParity {
  private static final int ROUNDS = 8;
  private static final int BOXES = 300;
  private static final int BOX_DOUBLES = 6;
  private static final double SPREAD = 300.0;
  private static final double LARGEST = 16.0;
  private static final double SMALLEST = 0.3;
  private static final int LEAST_PIXELS = 8;
  private static final float FIELD_OF_VIEW = 1.2F;
  private static final float NEAR_PLANE = 0.05F;
  private static final float FAR_PLANE = 512.0F;
  private static final float DEEPEST = 0.002F;
  private final Random random;
  private final NativeCore core;
  private final Vec3 origin;
  private final DepthPyramid pyramid = new DepthPyramid();
  private final Vec3 camera;
  private final double[] params;

  private CullParity(NativeCore core, Random random) {
    this.core = core;
    this.random = random;
    this.origin = new Vec3(this.around(0.0), 64.0 + random.nextDouble(), this.around(0.0));
    this.pyramid.update(this.picture(), null);
    this.camera = this.origin.add(random.nextDouble(), random.nextDouble(), random.nextDouble());
    this.params = this.pyramid.params(this.camera, HiZ.NEAR);
  }

  /** Names the first part that differs, or null if all agree. */
  @Nullable
  public static String check(NativeCore core, long seed) {
    Random random = new Random(seed);
    for (int round = 0; round < ROUNDS; round++) {
      CullParity check = new CullParity(core, random);
      if (!check.samePyramid()) {
        return "depth pyramid";
      }
      if (!check.sameBoxes()) {
        return "box culling";
      }
    }
    return null;
  }

  private double around(double center) {
    return center + (this.random.nextDouble() - 0.5) * SPREAD;
  }

  private DepthPicture picture() {
    int width = LEAST_PIXELS + this.random.nextInt(120);
    int height = LEAST_PIXELS + this.random.nextInt(80);
    float[] depth = new float[width * height];
    for (int i = 0; i < depth.length; i++) {
      depth[i] = this.random.nextInt(4) == 0 ? 0.0F : this.random.nextFloat() * DEEPEST;
    }
    Matrix4f projection =
        new Matrix4f()
            .perspective(FIELD_OF_VIEW, (float) width / height, NEAR_PLANE, FAR_PLANE, true)
            .rotateX(this.random.nextFloat() - 0.5F)
            .rotateY((float) (this.random.nextFloat() * 2.0 * Math.PI));
    return new DepthPicture(
        depth, width, height, new DepthPicture.View(projection, this.origin, true));
  }

  private boolean samePyramid() {
    DepthPyramid.Levels built = this.pyramid.withoutSmallCopies();
    this.core.culling().buildPyramid(built);
    return Arrays.equals(built.data(), this.pyramid.levels().data());
  }

  private boolean sameBoxes() {
    double[] boxes = new double[BOXES * BOX_DOUBLES];
    byte[] expected = new byte[BOXES];
    for (int i = 0; i < BOXES; i++) {
      AABB box = this.randomBox();
      double[] corners = HiZ.corners(box);
      System.arraycopy(corners, 0, boxes, i * BOX_DOUBLES, BOX_DOUBLES);
      expected[i] = (byte) (HiZ.occludedJava(this.pyramid, this.camera, box) ? 1 : 0);
    }
    byte[] found = new byte[BOXES];
    this.core.culling().cullBoxes(this.pyramid, this.params, boxes, found);
    return Arrays.equals(expected, found);
  }

  private AABB randomBox() {
    double size =
        this.random.nextBoolean()
            ? SectionPos.SECTION_SIZE
            : SMALLEST + this.random.nextDouble() * LARGEST;
    Vec3 corner =
        new Vec3(
            this.around(this.origin.x), this.around(this.origin.y), this.around(this.origin.z));
    return new AABB(corner, corner.add(size, size, size));
  }
}
