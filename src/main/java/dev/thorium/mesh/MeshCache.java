package dev.thorium.mesh;

import java.nio.ByteBuffer;
import java.util.Iterator;
import java.util.LinkedHashMap;
import org.lwjgl.system.MemoryUtil;

public final class MeshCache {
   private final LinkedHashMap<Long, MeshCache.Entry> entries = new LinkedHashMap<>(4096, 0.75F, true);
   private final long budgetBytes;
   private long usedBytes;
   public volatile long hits;
   public volatile long misses;

   public MeshCache(long budgetBytes) {
      this.budgetBytes = budgetBytes;
   }

   public synchronized long usedBytes() {
      return this.usedBytes;
   }

   public static long hash(int[] ids, byte[] light) {
      long h = -7046029254386353131L;

      for (int i = 0; i < ids.length; i++) {
         h = (h ^ (ids[i] | (light[i] & 255L) << 32)) * -4658895280553007687L;
         h ^= h >>> 31;
      }

      return h;
   }

   public ThoriumMesh get(long key, long hash) {
      synchronized (this) {
         MeshCache.Entry entry = this.entries.get(key);
         if (entry != null && entry.hash == hash) {
            this.hits++;
            ByteBuffer data = entry.data;
            ThoriumMesh mesh = decode(data);
            mesh.animated = entry.animated;
            return mesh;
         } else {
            this.misses++;
            return null;
         }
      }
   }

   public void put(long key, long hash, ThoriumMesh mesh) {
      ByteBuffer data = encode(mesh);
      if (data.capacity() > this.budgetBytes / 4L) {
         MemoryUtil.memFree(data);
      } else {
         synchronized (this) {
            MeshCache.Entry old = this.entries.put(key, new MeshCache.Entry(hash, data, mesh.animated));
            if (old != null) {
               this.usedBytes = this.usedBytes - old.data.capacity();
               MemoryUtil.memFree(old.data);
            }

            this.usedBytes = this.usedBytes + data.capacity();
            Iterator<MeshCache.Entry> it = this.entries.values().iterator();

            while (this.usedBytes > this.budgetBytes && it.hasNext()) {
               MeshCache.Entry e = it.next();
               it.remove();
               this.usedBytes = this.usedBytes - e.data.capacity();
               MemoryUtil.memFree(e.data);
            }
         }
      }
   }

   public synchronized void clear() {
      for (MeshCache.Entry e : this.entries.values()) {
         MemoryUtil.memFree(e.data);
      }

      this.entries.clear();
      this.usedBytes = 0L;
   }

   private static ByteBuffer encode(ThoriumMesh mesh) {
      int ints = 20;

      for (int[] a : mesh.grid) {
         ints += a.length;
      }

      for (int[] a : mesh.free) {
         ints += a.length;
      }

      ints += mesh.translucentCentroids.length;
      ByteBuffer b = MemoryUtil.memAlloc(ints * 4);
      b.putLong(mesh.visibility);

      for (int l = 0; l < 2; l++) {
         for (int d = 0; d < 6; d++) {
            b.putInt(mesh.gridDirCounts[l][d]);
         }
      }

      b.putInt(mesh.grid[0].length).putInt(mesh.grid[1].length);
      b.putInt(mesh.free[0].length).putInt(mesh.free[1].length).putInt(mesh.free[2].length);
      b.putInt(mesh.translucentCentroids.length);

      for (int[] a : mesh.grid) {
         b.asIntBuffer().put(a);
         b.position(b.position() + a.length * 4);
      }

      for (int[] a : mesh.free) {
         b.asIntBuffer().put(a);
         b.position(b.position() + a.length * 4);
      }

      b.asFloatBuffer().put(mesh.translucentCentroids);
      b.clear();
      return b;
   }

   private static ThoriumMesh decode(ByteBuffer src) {
      ByteBuffer b = src.duplicate().order(src.order());
      ThoriumMesh mesh = new ThoriumMesh();
      mesh.visibility = b.getLong();

      for (int l = 0; l < 2; l++) {
         for (int d = 0; d < 6; d++) {
            mesh.gridDirCounts[l][d] = b.getInt();
         }
      }

      int[] lengths = new int[6];

      for (int i = 0; i < 6; i++) {
         lengths[i] = b.getInt();
      }

      for (int l = 0; l < 2; l++) {
         mesh.grid[l] = new int[lengths[l]];
         b.asIntBuffer().get(mesh.grid[l]);
         b.position(b.position() + lengths[l] * 4);
      }

      for (int l = 0; l < 3; l++) {
         mesh.free[l] = new int[lengths[2 + l]];
         b.asIntBuffer().get(mesh.free[l]);
         b.position(b.position() + lengths[2 + l] * 4);
      }

      mesh.translucentCentroids = new float[lengths[5]];
      b.asFloatBuffer().get(mesh.translucentCentroids);

      for (int l = 0; l < 2; l++) {
         MeshBounds.countGroups(mesh.grid[l], mesh.gridDirCounts[l], mesh.gridGroupCounts[l]);
      }

      MeshBounds.compute(mesh);
      return mesh;
   }

   private record Entry(long hash, ByteBuffer data, net.minecraft.client.renderer.texture.SpriteContents[] animated) {
   }
}
