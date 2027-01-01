package dev.thorium.mixin.misc;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import dev.thorium.render.ProjectionCapture;
import dev.thorium.render.SkyRows;
import dev.thorium.world.ThoriumWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.MoonPhase;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The game paints fog colour over the lower part of the sky (a full-screen layer) to hide the sun, moon and stars
 * below the horizon. The picture starts out in that same colour, so with none of them down there it changes nothing.
 */
@Mixin(SkyRenderer.class)
public class SkyRendererMixin {
   /** Half the diagonal of the sun and moon as seen from the camera, in degrees, rounded up. */
   @Unique
   private static final float THORIUM_SUN_RADIUS = 24.0F, THORIUM_MOON_RADIUS = 16.0F;
   /** The sky disc's lowest edge is 1.8 degrees up; a layer reaching higher covers part of it. */
   @Unique
   private static final float THORIUM_DISC_EDGE = 1.5F;
   @Unique
   private boolean thoriumSkipSun;
   @Unique
   private boolean thoriumSkipMoon;
   @Unique
   private boolean thoriumSkipOccluder;
   @Unique
   private float thoriumLayerTop;
   @Unique
   private int thoriumRows = -1;

   @Inject(method = "render", at = @At("HEAD"), require = 0)
   private void thoriumPlan(SkyRenderState state, RenderPass pass, Vector4f fogColor, CallbackInfo ci) {
      float sun = thoriumElevation(state.sunAngle);
      float moon = thoriumElevation(state.moonAngle);
      boolean layer = state.hasSkyOccluder;
      this.thoriumLayerTop = state.occluderStartAngle;
      this.thoriumSkipSun = state.rainBrightness <= 0.0F || layer && sun + THORIUM_SUN_RADIUS < state.occluderEndAngle;
      this.thoriumSkipMoon = state.rainBrightness <= 0.0F || layer && moon + THORIUM_MOON_RADIUS < state.occluderEndAngle;
      this.thoriumSkipOccluder = layer
         && state.occluderStartAngle < THORIUM_DISC_EDGE
         && state.starBrightness <= 0.0F
         && state.sunriseAndSunsetColor != null
         && state.sunriseAndSunsetColor.w() <= 0.001F
         && (this.thoriumSkipSun || sun - THORIUM_SUN_RADIUS > state.occluderStartAngle)
         && (this.thoriumSkipMoon || moon - THORIUM_MOON_RADIUS > state.occluderStartAngle);
   }

   @Unique
   private static float thoriumElevation(float angle) {
      return (float)Math.toDegrees(Math.asin(Math.cos(angle)));
   }

   @Inject(method = "renderSun", at = @At("HEAD"), cancellable = true, require = 0)
   private void thoriumSun(RenderPass pass, float brightness, PoseStack pose, CallbackInfo ci) {
      if (this.thoriumSkipSun) {
         ci.cancel();
      }
   }

   @Inject(method = "renderMoon", at = @At("HEAD"), cancellable = true, require = 0)
   private void thoriumMoon(RenderPass pass, MoonPhase phase, float brightness, PoseStack pose, CallbackInfo ci) {
      if (this.thoriumSkipMoon) {
         ci.cancel();
      }
   }

   /** Above its starting height the layer is see-through, so only the rows that reach below it are drawn. */
   @Inject(method = "renderSkyOccluder", at = @At("HEAD"), cancellable = true, require = 0)
   private void thoriumOccluder(RenderPass pass, Vector4f color, CallbackInfo ci) {
      this.thoriumRows = -1;
      if (this.thoriumSkipOccluder) {
         ci.cancel();
      } else if (ThoriumWorld.INSTANCE.isActive()) {
         GpuBufferSlice buffer = RenderSystem.getProjectionMatrixBuffer();
         Matrix4f projection = buffer == null ? null : ProjectionCapture.get(buffer.buffer());
         if (projection != null) {
            int height = Minecraft.getInstance().gameRenderer.mainRenderTarget().height;
            int rows = SkyRows.below(this.thoriumLayerTop, projection, RenderSystem.getModelViewMatrixCopy(), height);
            if (rows == 0) {
               ci.cancel();
            } else if (rows < height) {
               this.thoriumRows = rows;
            }
         }
      }
   }

   @WrapOperation(
      method = "renderSkyOccluder",
      at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;draw(IIII)V"),
      require = 0
   )
   private void thoriumDrawRows(RenderPass pass, int vertices, int instances, int firstVertex, int firstInstance, Operation<Void> draw) {
      if (this.thoriumRows > 0) {
         pass.enableScissor(0, 0, Minecraft.getInstance().gameRenderer.mainRenderTarget().width, this.thoriumRows);
      }
      draw.call(pass, vertices, instances, firstVertex, firstInstance);
      if (this.thoriumRows > 0) {
         pass.disableScissor();
      }
   }
}
