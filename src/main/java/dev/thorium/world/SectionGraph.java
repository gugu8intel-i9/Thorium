package dev.thorium.world;

import dev.thorium.mesh.BitVisGraph;
import dev.thorium.mesh.Dir;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

public final class SectionGraph {
   private final List<ThoriumSection> visible = new ArrayList<>(8192);
   private final ArrayList<ThoriumSection> queue = new ArrayList<>(8192);
   private final FrustumIntersection frustum = new FrustumIntersection();
   private final Matrix4f matrix = new Matrix4f();
   private int frame;
   private static int visibleStamp;

   public static int lastStamp() {
      return visibleStamp;
   }

   private void stampVisible() {
      int stamp = ++visibleStamp;
      int i = 0;

      for (int n = this.visible.size(); i < n; i++) {
         this.visible.get(i).seenStamp = stamp;
      }
   }

   public List<ThoriumSection> visible() {
      return this.visible;
   }

   public void update(SectionManager manager, Vec3 camera, Matrix4f viewProjection, int renderDistance, boolean caveCulling) {
      this.walk(manager, camera, viewProjection, renderDistance, caveCulling);
      this.stampVisible();
   }

   private void walk(SectionManager manager, Vec3 camera, Matrix4f viewProjection, int renderDistance, boolean caveCulling) {
      this.frame++;
      this.visible.clear();
      this.queue.clear();
      this.frustum.set(this.matrix.set(viewProjection), false);
      int camX = SectionPos.blockToSectionCoord(camera.x);
      int camY = SectionPos.blockToSectionCoord(camera.y);
      int camZ = SectionPos.blockToSectionCoord(camera.z);
      ThoriumSection start = (ThoriumSection)manager.sections().get(SectionPos.asLong(camX, camY, camZ));
      if (start == null) {
         ObjectIterator var12 = manager.sections().values().iterator();

         while (var12.hasNext()) {
            ThoriumSection section = (ThoriumSection)var12.next();
            if (inRange(section, camX, camZ, renderDistance) && this.inFrustum(section, camera)) {
               this.visible.add(section);
            }
         }

         this.visible.sort((a, b) -> Integer.compare(distance(a, camX, camY, camZ), distance(b, camX, camY, camZ)));
      } else {
         NativeGraph nativeGraph = manager.nativeGraph();
         if (nativeGraph != null && start.nativeSlot >= 0) {
            nativeGraph.walk(start, camera, camX, camY, camZ, viewProjection, renderDistance, caveCulling, this.visible);
         } else {
            this.walkJava(start, camera, camX, camY, camZ, viewProjection, renderDistance, caveCulling);
         }
      }
   }

   void walkJava(ThoriumSection start, Vec3 camera, int camX, int camY, int camZ, Matrix4f viewProjection, int renderDistance, boolean caveCulling) {
      this.frame++;
      this.visible.clear();
      this.queue.clear();
      this.frustum.set(this.matrix.set(viewProjection), false);
      start.visitedFrame = this.frame;
      start.travelDirs = 0;
      start.entryFace = -1;
      this.queue.add(start);

      for (int head = 0; head < this.queue.size(); head++) {
         ThoriumSection section = this.queue.get(head);
         this.visible.add(section);

         for (int out = 0; out < 6; out++) {
            ThoriumSection next = section.neighbors[out];
            if (next != null && next.visitedFrame != this.frame) {
               int opposite = out ^ 1;
               if ((section.travelDirs & 1 << opposite) == 0
                  && (!caveCulling || section.entryFace < 0 || BitVisGraph.connected(section.visibility, section.entryFace, out))
                  && inRange(next, camX, camZ, renderDistance)
                  && this.inFrustum(next, camera)) {
                  next.visitedFrame = this.frame;
                  next.entryFace = opposite;
                  next.travelDirs = section.travelDirs | 1 << out;
                  this.queue.add(next);
               }
            }
         }
      }
   }

   private static boolean inRange(ThoriumSection section, int camX, int camZ, int renderDistance) {
      int dx = section.x - camX;
      int dz = section.z - camZ;
      return dx * dx + dz * dz <= (renderDistance + 1) * (renderDistance + 1);
   }

   private static int distance(ThoriumSection s, int x, int y, int z) {
      int dx = s.x - x;
      int dy = s.y - y;
      int dz = s.z - z;
      return dx * dx + dy * dy + dz * dz;
   }

   private boolean inFrustum(ThoriumSection section, Vec3 camera) {
      float minX = (float)(section.minBlockX() - camera.x);
      float minY = (float)(section.minBlockY() - camera.y);
      float minZ = (float)(section.minBlockZ() - camera.z);
      return this.frustum.testAab(minX, minY, minZ, minX + 16.0F, minY + 16.0F, minZ + 16.0F);
   }

   static {
      if (Dir.OPPOSITE[1] != 0) {
         throw new IllegalStateException("Direction order changed");
      }
   }
}
