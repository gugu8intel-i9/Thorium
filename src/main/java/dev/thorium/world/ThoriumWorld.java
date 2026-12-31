package dev.thorium.world;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.thorium.Thorium;
import dev.thorium.compat.Shaders;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.cull.HiZ;
import dev.thorium.gpu.Gpu;
import dev.thorium.mesh.BlockStateTable;
import dev.thorium.mesh.MaterialRegistry;
import dev.thorium.mesh.SpriteRegistry;
import dev.thorium.mesh.ThoriumMesher;
import dev.thorium.render.ProjectionCapture;
import dev.thorium.render.Residency;
import dev.thorium.render.TerrainPipeline;
import dev.thorium.render.TerrainStorage;
import dev.thorium.render.TerrainTuner;
import it.unimi.dsi.fastutil.longs.LongIterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ChunkLoadingRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

public final class ThoriumWorld {
   public static final ThoriumWorld INSTANCE = new ThoriumWorld();
   @Nullable
   private Boolean active;
   @Nullable
   private TerrainStorage storage;
   @Nullable
   private TerrainPipeline pipeline;
   private int[] cullCoords = new int[12288];
   private long[] cullMasks = new long[4096];
   private float[] cullAll = new float[24576];
   private byte[] cullBoxes = new byte[1179648];
   private final float[] frustum = new float[16];
   @Nullable
   private SectionManager manager;
   private final SectionGraph graph = new SectionGraph();
   private final Matrix4f viewProjection = new Matrix4f();
   @Nullable
   private SpriteRegistry sprites;
   @Nullable
   private MaterialRegistry materials;

   private ThoriumWorld() {
   }

   public boolean isActive() {
      if (this.active == null) {
         this.active = this.decide();
      }

      return this.active;
   }

   private boolean decide() {
      if (Shaders.SODIUM) {
         Thorium.LOGGER.info("Sodium is installed: it draws the terrain (shader packs work through Iris), Thorium speeds up the rest");
         return false;
      } else if (!ThoriumConfig.get().terrainRenderer) {
         Thorium.LOGGER.info("Thorium terrain disabled in config, using vanilla chunk rendering");
         return false;
      } else {
         DeviceInfo info = RenderSystem.getDevice().getDeviceInfo();
         if (!"OpenGL".equals(info.backendName())) {
            Thorium.LOGGER.warn("Thorium terrain needs the OpenGL backend (running {}), using vanilla chunk rendering", info.backendName());
            return false;
         } else if (Gpu.get() == null) {
            return false;
         } else {
            Thorium.LOGGER.info("Thorium terrain active: own chunk builder, greedy grid quads, vertex pulling");
            return true;
         }
      }
   }

   @Nullable
   public SectionManager manager() {
      return this.manager;
   }

   @Nullable
   public TerrainPipeline pipeline() {
      return this.pipeline;
   }

   @Nullable
   public TerrainStorage storage() {
      return this.storage;
   }

   public List<ThoriumSection> visibleSections() {
      return this.graph.visible();
   }

   public void reset(ClientLevel level, Options options) {
      this.closeLevel();
      if (this.storage == null) {
         this.storage = new TerrainStorage();
         this.pipeline = new TerrainPipeline(this.storage);
         TerrainTuner.INSTANCE.applySaved(this.pipeline);
      }

      boolean cutoutLeaves = (Boolean)options.cutoutLeaves().get();
      LeavesBlock.setCutoutLeaves(cutoutLeaves);
      Minecraft minecraft = Minecraft.getInstance();
      long start = System.nanoTime();
      BlockStateTable table = new BlockStateTable(minecraft.getModelManager().getBlockStateModelSet(), cutoutLeaves);
      this.sprites = new SpriteRegistry();
      this.materials = new MaterialRegistry();
      this.storage.resetMaterials();
      ThoriumMesher mesher = new ThoriumMesher(
         table,
         this.sprites,
         this.materials,
         minecraft.getBlockColors(),
         minecraft.getModelManager().getFluidStateModelSet(),
         (Boolean)options.ambientOcclusion().get()
      );
      this.manager = new SectionManager(level, mesher, this.storage);
      this.manager.scanLoadedChunks(minecraft.gameRenderer.mainCamera().position(), options.getEffectiveRenderDistance());
      HiZ.INSTANCE.reset();
      Thorium.LOGGER.info("Thorium terrain reset in {} ms", (System.nanoTime() - start) / 1000000L);
   }

   public void closeLevel() {
      if (this.manager != null) {
         this.manager.close();
         this.manager = null;
      }

      this.graph.visible().clear();
   }

   public void markDirty(int sx, int sy, int sz, boolean playerChanged) {
      if (this.manager != null) {
         this.manager.markDirty(sx, sy, sz, playerChanged);
      }
   }

   /** A chunk's light has arrived (or a server replaced the chunk in place). */
   public void onChunkLit(int cx, int cz) {
      if (this.manager != null) {
         this.manager.onChunkLit(cx, cz);
      }
   }

   public void applyChunkChanges(ChunkLoadingRenderState chunks) {
      SectionManager manager = this.manager;
      if (manager != null) {
         LongIterator removed = chunks.removedLoadedChunks.iterator();

         while (removed.hasNext()) {
            long pos = removed.nextLong();
            manager.onChunkUnloaded(ChunkPos.getX(pos), ChunkPos.getZ(pos));
         }

         LongIterator added = chunks.addedLoadedChunks.iterator();

         while (added.hasNext()) {
            long pos = added.nextLong();
            manager.onChunkLoaded(ChunkPos.getX(pos), ChunkPos.getZ(pos));
         }
      }
   }

   public void beginFrame(CameraRenderState camera, ChunkLoadingRenderState chunks) {
      SectionManager manager = this.manager;
      if (manager != null && this.pipeline != null) {
         this.applyChunkChanges(chunks);
         int renderDistance = Minecraft.getInstance().options.getEffectiveRenderDistance();
         ProfilerFiller profiler = Profiler.get();
         profiler.push("thorium_chunk_updates");
         manager.update(camera.pos, renderDistance, this.graph.visible());
         this.storage.syncMaterials(this.materials, this.sprites);
         profiler.popPush("thorium_visibility");
         ProjectionCapture.viewProjection(camera, this.viewProjection);
         this.graph.update(manager, camera.pos, this.viewProjection, renderDistance, Minecraft.getInstance().smartCull);
         profiler.popPush("thorium_residency");
         Residency.update(this.storage, this.graph.visible(), camera.pos.x, camera.pos.y, camera.pos.z);
         profiler.popPush("thorium_draw_lists");
         this.cullVisible(camera.pos);
         this.pipeline
            .prepare(this.graph.visible(), camera.pos, camera.viewRotationMatrix, this.viewProjection, section -> (section.cullMask & Long.MIN_VALUE) != 0L);
         profiler.pop();
      }
   }

   private void cullVisible(Vec3 camera) {
      List<ThoriumSection> visible = this.graph.visible();
      int n = visible.size();
      if (this.cullCoords.length < n * 3) {
         this.cullCoords = new int[n * 6];
         this.cullMasks = new long[n * 2];
         this.cullAll = new float[n * 12];
         this.cullBoxes = new byte[n * 2 * 288];
      }

      for (int i = 0; i < n; i++) {
         ThoriumSection s = visible.get(i);
         this.cullCoords[i * 3] = s.x;
         this.cullCoords[i * 3 + 1] = s.y;
         this.cullCoords[i * 3 + 2] = s.z;
         System.arraycopy(s.allBox, 0, this.cullAll, i * 6, 6);
         System.arraycopy(s.groupBoxes, 0, this.cullBoxes, i * 288, 288);
      }

      this.viewProjection.get(this.frustum);
      HiZ.INSTANCE.raster(visible, this.cullCoords);
      boolean occlusion = ThoriumConfig.get().sectionOcclusion && HiZ.INSTANCE.hasData();
      HiZ.INSTANCE.cullSections(this.cullCoords, this.cullAll, this.cullBoxes, this.frustum, n, this.cullMasks, camera.x, camera.y, camera.z, occlusion);

      for (int i = 0; i < n; i++) {
         visible.get(i).cullMask = this.cullMasks[i];
      }
   }

   public void endFrame() {
      if (this.pipeline != null) {
         this.pipeline.endFrame();
      }
   }

   /** {@code sky}: GL name of the sky picture terrain fades into (26.4's improved fog), or 0 for plain fog. */
   public boolean render(RenderTarget target, int sky, boolean translucent) {
      ProfilerFiller profiler = Profiler.get();
      profiler.push(translucent ? "thorium_draw_translucent" : "thorium_draw_opaque");
      boolean drawn = this.pipeline != null && this.manager != null && this.pipeline.render(target.getColorTexture(), target.getDepthTexture(), target.width, target.height, sky, translucent);
      profiler.pop();
      return drawn;
   }

   public boolean isSectionReady(BlockPos pos) {
      SectionManager manager = this.manager;
      if (manager == null) {
         return false;
      } else {
         ThoriumSection section = (ThoriumSection)manager.sections()
            .get(
               SectionPos.asLong(
                  SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getY()), SectionPos.blockToSectionCoord(pos.getZ())
               )
            );
         return section != null && section.built;
      }
   }

   public boolean allBuilt() {
      return this.manager == null || this.manager.pendingBuilds() == 0;
   }
}
