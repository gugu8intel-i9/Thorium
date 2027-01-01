package dev.thorium.world;

import dev.thorium.nativebridge.NativeLibrary;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.Arrays;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * The sections and how they are linked, in the Rust core's memory, for it to find those in view.
 */
final class NativeGraph {
  private static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT;
  private static final ValueLayout.OfLong LONG = ValueLayout.JAVA_LONG;
  private static final ValueLayout ADDR = ValueLayout.ADDRESS;
  private static final MethodHandle WALK =
      NativeLibrary.linkHeap(
          "thorium_graph_walk",
          FunctionDescriptor.of(
              INT, ADDR, ADDR, INT, ADDR, INT, INT, ADDR, ADDR, INT, INT, ADDR, INT));
  private static final int FIRST_SECTIONS = 4096;
  private static final int PLANES = 6;
  private static final int PLANE_FLOATS = 4;

  /** A section's record: x, y, z, whether it is used, its visibility and its six neighbors. */
  private static final long NODE_BYTES = 48L;

  private static final long USED = 12L;
  private static final long VISIBILITY = 16L;
  private static final long NEIGHBORS = 24L;
  private final IntList freeSlots = new IntArrayList();
  private Memory memory = new Memory(FIRST_SECTIONS);
  private ThoriumSection[] bySlot = new ThoriumSection[FIRST_SECTIONS];
  private int used;
  private int frame;

  private static final class Memory {
    private final Arena arena = Arena.ofConfined();
    private final MemorySegment nodes;
    private final MemorySegment scratch;
    private final MemorySegment out;

    Memory(int sections) {
      this.nodes = this.arena.allocate(NODE_BYTES * sections, Long.BYTES);
      this.scratch = this.arena.allocate(LONG, sections);
      this.out = this.arena.allocate(INT, sections);
    }
  }

  private void grow() {
    Memory bigger = new Memory(this.bySlot.length * 2);
    bigger.nodes.copyFrom(this.memory.nodes);
    bigger.scratch.copyFrom(this.memory.scratch);
    this.memory.arena.close();
    this.memory = bigger;
    this.bySlot = Arrays.copyOf(this.bySlot, this.bySlot.length * 2);
  }

  private int freeSlot() {
    if (!this.freeSlots.isEmpty()) {
      return this.freeSlots.removeLast();
    }
    if (this.used == this.bySlot.length) {
      this.grow();
    }
    this.used++;
    return this.used - 1;
  }

  void add(ThoriumSection section) {
    int slot = this.freeSlot();
    section.nativeSlot = slot;
    this.bySlot[slot] = section;
    long node = slot * NODE_BYTES;
    this.memory.nodes.set(INT, node, section.chunkX);
    this.memory.nodes.set(INT, node + Integer.BYTES, section.sectionY);
    this.memory.nodes.set(INT, node + 2L * Integer.BYTES, section.chunkZ);
    this.memory.nodes.set(INT, node + USED, 1);
    this.memory.scratch.setAtIndex(LONG, slot, 0L);
    this.setVisibility(section);
    for (int side = 0; side < section.neighbors.length; side++) {
      ThoriumSection neighbor = section.neighbors[side];
      int other = neighbor == null ? -1 : neighbor.nativeSlot;
      this.link(slot, side, other);
      if (other >= 0) {
        this.link(other, side ^ 1, slot);
      }
    }
  }

  private void link(int slot, int side, int other) {
    this.memory.nodes.set(INT, slot * NODE_BYTES + NEIGHBORS + (long) side * Integer.BYTES, other);
  }

  void remove(ThoriumSection section) {
    int slot = section.nativeSlot;
    if (slot < 0) {
      return;
    }
    this.memory.nodes.set(INT, slot * NODE_BYTES + USED, 0);
    for (int side = 0; side < section.neighbors.length; side++) {
      ThoriumSection neighbor = section.neighbors[side];
      this.link(slot, side, -1);
      if (neighbor != null && neighbor.nativeSlot >= 0) {
        this.link(neighbor.nativeSlot, side ^ 1, -1);
      }
    }
    this.bySlot[slot] = null;
    section.nativeSlot = -1;
    this.freeSlots.add(slot);
  }

  void setVisibility(ThoriumSection section) {
    if (section.nativeSlot >= 0) {
      this.memory.nodes.set(LONG, section.nativeSlot * NODE_BYTES + VISIBILITY, section.visibility);
    }
  }

  private static float[] planes(Matrix4f viewProjection) {
    float[] planes = new float[PLANES * PLANE_FLOATS];
    for (int i = 0; i < PLANES; i++) {
      Vector4f plane = viewProjection.frustumPlane(i, new Vector4f());
      int at = i * PLANE_FLOATS;
      planes[at] = plane.x;
      planes[at + 1] = plane.y;
      planes[at + 2] = plane.z;
      planes[at + 3] = plane.w;
    }
    return planes;
  }

  /** Adds the sections in view from {@code start} to {@code visible}, near to far. */
  void walk(ThoriumSection start, Look look, List<ThoriumSection> visible) {
    this.frame++;
    View view = look.view();
    Vec3 camera = view.camera();
    int count;
    count =
        NativeLibrary.call(() ->
            (int)
                WALK.invokeExact(
                    this.memory.nodes,
                    this.memory.scratch,
                    this.used,
                    MemorySegment.ofArray(planes(look.viewProjection())),
                    start.nativeSlot,
                    this.frame,
                    MemorySegment.ofArray(new int[] {view.x(), view.y(), view.z()}),
                    MemorySegment.ofArray(new double[] {camera.x, camera.y, camera.z}),
                    view.distance(),
                    look.caveCulling() ? 1 : 0,
                    this.memory.out,
                    this.bySlot.length));
    for (int i = 0; i < count; i++) {
      visible.add(this.bySlot[this.memory.out.getAtIndex(INT, i)]);
    }
  }

  void close() {
    this.memory.arena.close();
  }
}
