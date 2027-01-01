package dev.thorium.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/** Checks that the Rust core finds the same sections in view as the Java code. */
public final class GraphParity {
  private static final int REACH = 6;
  private static final int HEIGHT = 2;
  private static final int VIEW_DISTANCE = 5;
  private static final int LEAST_FOUND = 10;
  private static final float FIELD_OF_VIEW = 1.2F;
  private static final float ASPECT = 1.6F;
  private static final float NEAR = 0.05F;
  private static final float FAR = 512.0F;
  private static final Vec3 CAMERA = new Vec3(3.5, 7.25, -4.75);

  private GraphParity() {}

  /** Describes the difference, or returns null if there is none. */
  @Nullable
  public static String check(long seed) {
    SectionMap sections = new SectionMap();
    NativeGraph graph = new NativeGraph();
    try {
      addSections(sections, graph, new Random(seed));
      Matrix4f viewProjection =
          new Matrix4f()
              .setPerspective(FIELD_OF_VIEW, ASPECT, FAR, NEAR, false)
              .rotateY(0.7F)
              .rotateX(0.2F);
      View view = View.of(CAMERA, VIEW_DISTANCE);
      Look look = new Look(view, viewProjection, true);
      ThoriumSection start =
          Objects.requireNonNull(sections.get(view.x(), view.y(), view.z()), "no section there");
      SectionGraph java = new SectionGraph();
      java.walk(start, look);
      List<ThoriumSection> found = new ArrayList<>();
      graph.walk(start, look, found);
      return found.equals(java.visible()) && found.size() >= LEAST_FOUND
          ? null
          : "visibility walk (" + found.size() + " vs " + java.visible().size() + ")";
    } finally {
      graph.close();
    }
  }

  private static void addSections(SectionMap sections, NativeGraph graph, Random random) {
    for (int x = -REACH; x <= REACH; x++) {
      for (int y = -HEIGHT; y <= HEIGHT; y++) {
        for (int z = -REACH; z <= REACH; z++) {
          graph.add(randomSection(sections.add(x, y, z), random));
        }
      }
    }
  }

  private static ThoriumSection randomSection(ThoriumSection section, Random random) {
    if (random.nextInt(3) == 0) {
      section.visibility = random.nextLong() & ThoriumSection.ALL_VISIBLE;
    }
    return section;
  }
}
