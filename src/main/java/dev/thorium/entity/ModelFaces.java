package dev.thorium.entity;

import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.thorium.compat.Shaders;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.cull.Culling;
import dev.thorium.entity.BoxShape.Tint;
import dev.thorium.mixin.entity.RenderSetupAccess;
import dev.thorium.mixin.entity.RenderTypeAccess;
import dev.thorium.mixin.entity.TextureBindingAccess;
import dev.thorium.render.ProjectionCapture;
import java.util.Collection;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.Submit;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/** Leaves out the sides of mobs, chests and the like that face away from you. */
public final class ModelFaces {
  private static final int OPAQUE = 0xFF;
  private static final int ALPHA_SHIFT = 24;
  private static final Vector3f EYE = new Vector3f();
  private static final Matrix4f VIEW = new Matrix4f();
  private static @Nullable Thread drawing;
  private static Kind kind = Kind.ALL_SIDES;
  private static @Nullable SolidTexture texture;

  private ModelFaces() {}

  /** Which sides of a model are left out. */
  private enum Kind {
    ALL_SIDES,
    /** The graphics card throws away the sides that are turned away. */
    ONE_SIDED,
    /** Both faces of each side are drawn, but solid boxes hide their own far sides. */
    TWO_SIDED
  }

  /** The models of the world are next. */
  public static void beginWorld(CameraRenderState camera) {
    drawing = null;
    if (!ThoriumConfig.get().entityFaceCulling || Shaders.inShadowPass()) {
      return;
    }
    // The one point that lands on no pixel and every pixel: where the view rays meet.
    Vector4f eye = new Vector4f(0.0F, 0.0F, 1.0F, 0.0F);
    ProjectionCapture.viewProjection(camera, VIEW).invert().transform(eye);
    EYE.set(eye.x / eye.w, eye.y / eye.w, eye.z / eye.w);
    drawing = EYE.isFinite() ? Thread.currentThread() : null;
  }

  /** The models of the world are done; those in menus are drawn as always. */
  public static void endWorld() {
    drawing = null;
  }

  /** The model is done; whatever else is made of boxes keeps every side. */
  public static void endModel() {
    kind = Kind.ALL_SIDES;
    texture = null;
  }

  /** This model is next. */
  public static void beginModel(Submit<?> model) {
    RenderType type = model.renderType();
    if (drawing == null || type.hasBlending()) {
      return;
    }
    RenderTypeAccess access = (RenderTypeAccess) type;
    if (access.thoriumPipeline().isCull()) {
      kind = Kind.ONE_SIDED;
    } else if (model.uvMapping() == null
        && model.sheetedDecalPose() == null
        && model.tintedColor() >>> ALPHA_SHIFT == OPAQUE) {
      Collection<?> textures = texturesOf(access.thoriumSetup());
      if (textures.size() == 1) {
        kind = Kind.TWO_SIDED;
        Object only = textures.iterator().next();
        texture = SolidTexture.at(((TextureBindingAccess) only).thoriumLocation());
      }
    }
  }

  private static Collection<?> texturesOf(Object renderSetup) {
    return ((RenderSetupAccess) renderSetup).thoriumTextures().values();
  }

  /** Whether boxes are drawn here now, rather than by Minecraft. */
  public static boolean isDrawing() {
    return Thread.currentThread().equals(drawing);
  }

  /** Draws a box, or returns false to leave it to Minecraft. */
  public static boolean draw(BoxShape box, Pose pose, VertexConsumer to, Tint tint) {
    if (!box.isPlain()) {
      return false;
    }
    box.place(pose.pose());
    int hidden = hiddenSides(box);
    Culling.countSides(Integer.bitCount(hidden));
    box.write(pose, to, tint, hidden);
    return true;
  }

  private static int hiddenSides(BoxShape box) {
    return switch (kind) {
      case ALL_SIDES -> 0;
      case ONE_SIDED -> box.turnedAway(EYE);
      case TWO_SIDED ->
          box.isClosed() && texture != null && texture.covers(box) ? box.coveredByFront(EYE) : 0;
    };
  }
}
