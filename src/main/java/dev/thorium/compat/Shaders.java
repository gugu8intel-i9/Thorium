package dev.thorium.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.MethodHandles.Lookup;
import net.fabricmc.loader.api.FabricLoader;

public final class Shaders {
   public static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");
   public static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");
   private static final Object API;
   private static final MethodHandle SHADOW_PASS;
   private static final MethodHandle PACK_IN_USE;

   private Shaders() {
   }

   public static boolean inShadowPass() {
      if (API == null) {
         return IRIS;
      } else {
         try {
            return (boolean)SHADOW_PASS.invoke((Object)API);
         } catch (Throwable var1) {
            return true;
         }
      }
   }

   public static boolean packInUse() {
      if (API == null) {
         return IRIS;
      } else {
         try {
            return (boolean)PACK_IN_USE.invoke((Object)API);
         } catch (Throwable var1) {
            return true;
         }
      }
   }

   static {
      Object api = null;
      MethodHandle shadow = null;
      MethodHandle inUse = null;
      if (IRIS) {
         try {
            Class<?> type = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            api = type.getMethod("getInstance").invoke(null);
            Lookup lookup = MethodHandles.publicLookup();
            shadow = lookup.findVirtual(type, "isRenderingShadowPass", MethodType.methodType(boolean.class));
            inUse = lookup.findVirtual(type, "isShaderPackInUse", MethodType.methodType(boolean.class));
         } catch (Throwable var5) {
            api = null;
         }
      }

      API = api;
      SHADOW_PASS = shadow;
      PACK_IN_USE = inUse;
   }
}
