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
   private boolean thorium$skipSun;
   @Unique
   private boolean thorium$skipMoon;
   @Unique
   private boolean thorium$skipOccluder;
   @Unique
   private float thorium$layerTop;
   @Unique
   private int thorium$rows = -1;

   @Inject(method = "render", at = @At("HEAD"), require = 0)
   private void thorium$plan(SkyRenderState state, RenderPass pass, Vector4f fogColor, CallbackInfo ci) {
      float sun = thorium$elevation(state.sunAngle);
      float moon = thorium$elevation(state.moonAngle);
      boolean layer = state.hasSkyOccluder;
      this.thorium$layerTop = state.occluderStartAngle;
      this.thorium$skipSun = state.rainBrightness <= 0.0F || layer && sun + THORIUM_SUN_RADIUS < state.occluderEndAngle;
      this.thorium$skipMoon = state.rainBrightness <= 0.0F || layer && moon + THORIUM_MOON_RADIUS < state.occluderEndAngle;
      this.thorium$skipOccluder = layer
         && state.occluderStartAngle < THORIUM_DISC_EDGE
         && state.starBrightness <= 0.0F
         && state.sunriseAndSunsetColor != null
         && state.sunriseAndSunsetColor.w() <= 0.001F
         && (this.thorium$skipSun || sun - THORIUM_SUN_RADIUS > state.occluderStartAngle)
         && (this.thorium$skipMoon || moon - THORIUM_MOON_RADIUS > state.occluderStartAngle);
   }

   @Unique
   private static float thorium$elevation(float angle) {
      return (float)Math.toDegrees(Math.asin(Math.cos(angle)));
   }

   @Inject(method = "renderSun", at = @At("HEAD"), cancellable = true, require = 0)
   private void thorium$sun(RenderPass pass, float brightness, PoseStack pose, CallbackInfo ci) {
      if (this.thorium$skipSun) {
         ci.cancel();
      }
   }

   @Inject(method = "renderMoon", at = @At("HEAD"), cancellable = true, require = 0)
   private void thorium$moon(RenderPass pass, MoonPhase phase, float brightness, PoseStack pose, CallbackInfo ci) {
      if (this.thorium$skipMoon) {
         ci.cancel();
      }
   }

   /** Above its starting height the layer is see-through, so only the rows that reach below it are drawn. */
   @Inject(method = "renderSkyOccluder", at = @At("HEAD"), cancellable = true, require = 0)
   private void thorium$occluder(RenderPass pass, Vector4f color, CallbackInfo ci) {
      this.thorium$rows = -1;
      if (this.thorium$skipOccluder) {
         ci.cancel();
      } else if (ThoriumWorld.INSTANCE.isActive()) {
         GpuBufferSlice buffer = RenderSystem.getProjectionMatrixBuffer();
         Matrix4f projection = buffer == null ? null : ProjectionCapture.get(buffer.buffer());
         if (projection != null) {
            int height = Minecraft.getInstance().gameRenderer.mainRenderTarget().height;
            int rows = SkyRows.below(this.thorium$layerTop, projection, RenderSystem.getModelViewMatrixCopy(), height);
            if (rows == 0) {
               ci.cancel();
            } else if (rows < height) {
               this.thorium$rows = rows;
            }
         }
      }
   }

   @WrapOperation(
      method = "renderSkyOccluder",
      at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;draw(IIII)V"),
      require = 0
   )
   private void thorium$drawRows(RenderPass pass, int vertices, int instances, int firstVertex, int firstInstance, Operation<Void> draw) {
      if (this.thorium$rows > 0) {
         pass.enableScissor(0, 0, Minecraft.getInstance().gameRenderer.mainRenderTarget().width, this.thorium$rows);
      }
      draw.call(pass, vertices, instances, firstVertex, firstInstance);
      if (this.thorium$rows > 0) {
         pass.disableScissor();
      }
   }
}
