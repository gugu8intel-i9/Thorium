package dev.thorium.world;

import dev.thorium.nativebridge.NativeLibrary;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

public final class NativeGraph {
   private static final ValueLayout INT = ValueLayout.JAVA_INT;
   private static final ValueLayout ADDR = ValueLayout.ADDRESS;
   private static final MethodHandle WALK = NativeLibrary.linkHeap("thorium_graph_walk", FunctionDescriptor.of( INT, ADDR, ADDR, INT, ADDR, INT, INT, ADDR, ADDR, INT, INT, ADDR, INT ));
   private static final long NODE_BYTES = 48L;
   private static final long SCRATCH_BYTES = 8L;
   private Arena arena = Arena.ofConfined();
   private MemorySegment nodes;
   private MemorySegment scratch;
   private MemorySegment out;
   private final MemorySegment planes;
   private final MemorySegment camSection;
   private final MemorySegment camPos;
   private ThoriumSection[] bySlot;
   private int capacity;
   private int used;
   private final IntArrayList freeSlots = new IntArrayList();
   private int frame;

   public NativeGraph() {
      this.capacity = 4096;
      this.nodes = this.arena.allocate(48L * this.capacity, 8L);
      this.scratch = this.arena.allocate(8L * this.capacity, 8L);
      this.out = this.arena.allocate(4L * this.capacity, 4L);
      this.planes = Arena.global().allocate(96L, 4L);
      this.camSection = Arena.global().allocate(12L, 4L);
      this.camPos = Arena.global().allocate(24L, 8L);
      this.bySlot = new ThoriumSection[this.capacity];
   }

   private void grow() {
      int newCapacity = this.capacity * 2;
      Arena next = Arena.ofConfined();
      MemorySegment newNodes = next.allocate(48L * newCapacity, 8L);
      MemorySegment newScratch = next.allocate(8L * newCapacity, 8L);
      newNodes.copyFrom(this.nodes);
      newScratch.copyFrom(this.scratch);
      this.out = next.allocate(4L * newCapacity, 4L);
      this.arena.close();
      this.arena = next;
      this.nodes = newNodes;
      this.scratch = newScratch;
      this.bySlot = Arrays.copyOf(this.bySlot, newCapacity);
      this.capacity = newCapacity;
   }

   public void add(ThoriumSection section) {
      int slot;
      if (!this.freeSlots.isEmpty()) {
         slot = this.freeSlots.removeInt(this.freeSlots.size() - 1);
      } else {
         if (this.used == this.capacity) {
            this.grow();
         }

         slot = this.used++;
      }

      section.nativeSlot = slot;
      this.bySlot[slot] = section;
      long base = slot * 48L;
      this.nodes.set(ValueLayout.JAVA_INT, base, section.x);
      this.nodes.set(ValueLayout.JAVA_INT, base + 4L, section.y);
      this.nodes.set(ValueLayout.JAVA_INT, base + 8L, section.z);
      this.nodes.set(ValueLayout.JAVA_INT, base + 12L, 1);
      this.scratch.set(ValueLayout.JAVA_LONG, slot * 8L, 0L);
      this.setVisibility(section);
      this.refreshLinks(section);
   }

   public void remove(ThoriumSection section) {
      int slot = section.nativeSlot;
      if (slot >= 0) {
         long base = slot * 48L;
         this.nodes.set(ValueLayout.JAVA_INT, base + 12L, 0);

         for (int d = 0; d < 6; d++) {
            this.nodes.set(ValueLayout.JAVA_INT, base + 24L + d * 4, -1);
            ThoriumSection n = section.neighbors[d];
            if (n != null && n.nativeSlot >= 0) {
               this.nodes.set(ValueLayout.JAVA_INT, n.nativeSlot * 48L + 24L + (d ^ 1) * 4, -1);
            }
         }

         this.bySlot[slot] = null;
         section.nativeSlot = -1;
         this.freeSlots.add(slot);
      }
   }

   public void setVisibility(ThoriumSection section) {
      if (section.nativeSlot >= 0) {
         this.nodes.set(ValueLayout.JAVA_LONG, section.nativeSlot * 48L + 16L, section.visibility);
      }
   }

   public void refreshLinks(ThoriumSection section) {
      long base = section.nativeSlot * 48L;

      for (int d = 0; d < 6; d++) {
         ThoriumSection n = section.neighbors[d];
         int slot = n == null ? -1 : n.nativeSlot;
         this.nodes.set(ValueLayout.JAVA_INT, base + 24L + d * 4, slot);
         if (slot >= 0) {
            this.nodes.set(ValueLayout.JAVA_INT, slot * 48L + 24L + (d ^ 1) * 4, section.nativeSlot);
         }
      }
   }

   static float[] planes(Matrix4f m) {
      return new float[]{
         m.m03() + m.m00(),
         m.m13() + m.m10(),
         m.m23() + m.m20(),
         m.m33() + m.m30(),
         m.m03() - m.m00(),
         m.m13() - m.m10(),
         m.m23() - m.m20(),
         m.m33() - m.m30(),
         m.m03() + m.m01(),
         m.m13() + m.m11(),
         m.m23() + m.m21(),
         m.m33() + m.m31(),
         m.m03() - m.m01(),
         m.m13() - m.m11(),
         m.m23() - m.m21(),
         m.m33() - m.m31(),
         m.m03() + m.m02(),
         m.m13() + m.m12(),
         m.m23() + m.m22(),
         m.m33() + m.m32(),
         m.m03() - m.m02(),
         m.m13() - m.m12(),
         m.m23() - m.m22(),
         m.m33() - m.m32()
      };
   }

   public void walk(
      ThoriumSection start,
      Vec3 camera,
      int camX,
      int camY,
      int camZ,
      Matrix4f viewProjection,
      int renderDistance,
      boolean caveCulling,
      List<ThoriumSection> visible
   ) {
      this.frame++;
      MemorySegment.copy(planes(viewProjection), 0, this.planes, ValueLayout.JAVA_FLOAT, 0L, 24);
      this.camSection.set(ValueLayout.JAVA_INT, 0L, camX);
      this.camSection.set(ValueLayout.JAVA_INT, 4L, camY);
      this.camSection.set(ValueLayout.JAVA_INT, 8L, camZ);
      this.camPos.set(ValueLayout.JAVA_DOUBLE, 0L, camera.x);
      this.camPos.set(ValueLayout.JAVA_DOUBLE, 8L, camera.y);
      this.camPos.set(ValueLayout.JAVA_DOUBLE, 16L, camera.z);

      int count;
      try {
         count = (int)WALK.invokeExact(
               (MemorySegment)this.nodes,
               (MemorySegment)this.scratch,
               (int)this.used,
               (MemorySegment)this.planes,
               (int)start.nativeSlot,
               (int)this.frame,
               (MemorySegment)this.camSection,
               (MemorySegment)this.camPos,
               (int)renderDistance,
               (int)(caveCulling ? 1 : 0),
               (MemorySegment)this.out,
               (int)this.capacity
            );
      } catch (Throwable e) {
         throw NativeLibrary.failure(e);
      }

      for (int i = 0; i < count; i++) {
         visible.add(this.bySlot[this.out.getAtIndex(ValueLayout.JAVA_INT, (long)i)]);
      }
   }

   public void close() {
      this.arena.close();
   }

   @Nullable
   public static String selfTest() {
      Random random = new Random(7L);
      SectionManager.Standalone sections = new SectionManager.Standalone();
      NativeGraph graph = new NativeGraph();

      String var8;
      try {
         for (int x = -6; x <= 6; x++) {
            for (int y = -2; y <= 2; y++) {
               for (int z = -6; z <= 6; z++) {
                  ThoriumSection s = sections.add(x, y, z);
                  s.visibility = random.nextInt(3) == 0 ? random.nextLong() & 68719476735L : 68719476735L;
                  graph.add(s);
               }
            }
         }

         Matrix4f vp = new Matrix4f().setPerspective((float)Math.toRadians(70.0), 1.6F, 512.0F, 0.05F, false).rotateY(0.7F).rotateX(0.2F);
         Vec3 camera = new Vec3(3.5, 7.25, -4.75);
         SectionGraph java = new SectionGraph();
         java.walkJava(sections.get(0, 0, -1), camera, 0, 0, -1, vp, 5, true);
         ArrayList<ThoriumSection> nativeList = new ArrayList<>();
         graph.walk(sections.get(0, 0, -1), camera, 0, 0, -1, vp, 5, true, nativeList);
         if (nativeList.equals(java.visible()) && nativeList.size() >= 10) {
            return null;
         }

         var8 = "visibility walk (" + nativeList.size() + " vs " + java.visible().size() + ")";
      } finally {
         graph.close();
      }

      return var8;
   }
}
