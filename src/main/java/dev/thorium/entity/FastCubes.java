package dev.thorium.entity;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import dev.thorium.compat.Shaders;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.mixin.entity.RenderSetupAccessor;
import dev.thorium.mixin.entity.RenderTypeAccessor;
import dev.thorium.mixin.entity.TextureBindingAccessor;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart.Cube;
import net.minecraft.client.model.geom.ModelPart.Polygon;
import net.minecraft.client.model.geom.ModelPart.Vertex;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class FastCubes {
   private static boolean active;
   private static TextureOpacity modelOpacity;
   private static float eyeX;
   private static float eyeY;
   private static float eyeZ;
   private static Thread renderThread;
   private static final Matrix4f PROJECTION = new Matrix4f();
   private static Matrix4fc modelView = new Matrix4f();
   private static final float[] CORNERS = new float[24];
   private static final Vector3f SCRATCH = new Vector3f();
   public static long statFaces;
   public static long statSkipped;
   public static long statPrepareNanos;
   public static long statPrepares;

   private FastCubes() {
   }

   public static void setProjection(Matrix4f projection) {
      PROJECTION.set(projection);
   }

   public static void setModelView(Matrix4fc matrix) {
      modelView = new Matrix4f(matrix);
   }

   public static void beginLevel() {
      renderThread = Thread.currentThread();
      active = false;
      if (ThoriumConfig.get().entityFaceCulling && (!Shaders.IRIS || !Shaders.inShadowPass())) {
         Matrix4f inverse = new Matrix4f(PROJECTION).mul(modelView).invert();
         Vector4f eye = inverse.transform(new Vector4f(0.0F, 0.0F, 1.0F, 0.0F));
         if (Math.abs(eye.w) > 1.0E-12F) {
            eyeX = eye.x / eye.w;
            eyeY = eye.y / eye.w;
            eyeZ = eye.z / eye.w;
            active = Float.isFinite(eyeX) && Float.isFinite(eyeY) && Float.isFinite(eyeZ);
         }
      }
   }

   public static void endLevel() {
      active = false;
   }

   public static void beginModel(RenderType type, int color, boolean plain) {
      modelOpacity = null;
      if (active) {
         if (type.pipeline().isCull()) {
            modelOpacity = TextureOpacity.CULLED;
         } else if (plain && color >>> 24 == 255 && !type.hasBlending()) {
            Map<String, ?> textures = ((RenderSetupAccessor)(Object)((RenderTypeAccessor)(Object)type).thorium$state()).thorium$textures();
            if (textures.size() == 1) {
               Object binding = textures.values().iterator().next();
               modelOpacity = TextureOpacity.of(((TextureBindingAccessor)binding).thorium$location());
            }
         }
      }
   }

   public static void endModel() {
      modelOpacity = null;
   }

   public static TextureOpacity modelOpacity() {
      return active ? modelOpacity : null;
   }

   public static boolean covers(TextureOpacity opacity, Cube cube) {
      return opacity.covers(cube);
   }

   public static byte[] cornerMap(Cube cube, float[] cornerXyz) {
      int count = 0;
      int vertices = 0;

      for (Polygon polygon : cube.polygons) {
         vertices += polygon.vertices().length;
      }

      byte[] map = new byte[vertices];
      int at = 0;

      for (Polygon polygon : cube.polygons) {
         if (polygon.vertices().length != 4) {
            return null;
         }

         for (Vertex v : polygon.vertices()) {
            float x = v.worldX();
            float y = v.worldY();
            float z = v.worldZ();
            int found = -1;

            for (int c = 0; c < count; c++) {
               if (cornerXyz[c * 3] == x && cornerXyz[c * 3 + 1] == y && cornerXyz[c * 3 + 2] == z) {
                  found = c;
                  break;
               }
            }

            if (found < 0) {
               if (count == 8) {
                  return null;
               }

               cornerXyz[count * 3] = x;
               cornerXyz[count * 3 + 1] = y;
               cornerXyz[count * 3 + 2] = z;
               found = count++;
            }

            map[at++] = (byte)found;
         }
      }

      return map;
   }

   public static boolean compile(
      Cube cube, byte[] map, float[] cornerXyz, int corners, Pose pose, VertexConsumer builder, int light, int overlay, int color, int backFaces
   ) {
      if (Thread.currentThread() != renderThread) {
         return false;
      } else {
         Matrix4f matrix = pose.pose();
         Vector3f v = SCRATCH;
         float[] out = CORNERS;

         for (int c = 0; c < corners; c++) {
            matrix.transformPosition(cornerXyz[c * 3], cornerXyz[c * 3 + 1], cornerXyz[c * 3 + 2], v);
            out[c * 3] = v.x;
            out[c * 3 + 1] = v.y;
            out[c * 3 + 2] = v.z;
         }

         Polygon[] polygons = cube.polygons;
         int skip = 0;
         if (backFaces != 0 && polygons.length <= 32) {
            int front = 0;

            for (int p = 0; p < polygons.length; p++) {
               int a = map[p * 4] * 3;
               int b = map[p * 4 + 1] * 3;
               int c = map[p * 4 + 2] * 3;
               int d = map[p * 4 + 3] * 3;
               float px = out[c] - out[a];
               float py = out[c + 1] - out[a + 1];
               float pz = out[c + 2] - out[a + 2];
               float qx = out[d] - out[b];
               float qy = out[d + 1] - out[b + 1];
               float qz = out[d + 2] - out[b + 2];
               float nx = py * qz - pz * qy;
               float ny = pz * qx - px * qz;
               float nz = px * qy - py * qx;
               float ex = eyeX - out[a];
               float ey = eyeY - out[a + 1];
               float ez = eyeZ - out[a + 2];
               float dot = nx * ex + ny * ey + nz * ez;
               if (dot < 0.0F && dot * dot > 1.0E-8F * (nx * nx + ny * ny + nz * nz) * (ex * ex + ey * ey + ez * ez)) {
                  skip |= 1 << p;
               } else {
                  front++;
               }
            }

            if (backFaces == 2 && front == 0) {
               skip = 0;
            }

            statFaces += polygons.length;
            statSkipped = statSkipped + Integer.bitCount(skip);
         }

         for (int px = 0; px < polygons.length; px++) {
            if ((skip & 1 << px) == 0) {
               Polygon polygon = polygons[px];
               Vector3f normal = pose.transformNormal(polygon.normal(), v);
               float nx = normal.x();
               float ny = normal.y();
               float nz = normal.z();
               Vertex[] vertices = polygon.vertices();

               for (int i = 0; i < 4; i++) {
                  int o = map[px * 4 + i] * 3;
                  Vertex vertex = vertices[i];
                  builder.addVertex(out[o], out[o + 1], out[o + 2], color, vertex.u(), vertex.v(), overlay, light, nx, ny, nz);
               }
            }
         }

         return true;
      }
   }
}
