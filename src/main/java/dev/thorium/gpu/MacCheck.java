package dev.thorium.gpu;

import dev.thorium.Thorium;
import dev.thorium.nativebridge.NativeCore;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import net.minecraft.util.Util;
import net.minecraft.util.Util.OS;

public final class MacCheck {
   private static final boolean MAC = Util.getPlatform() == OS.OSX || Boolean.getBoolean("thorium.fakeMac");
   private static String swap = "";

   private MacCheck() {
   }

   public static void afterSwapInterval(boolean vsync) {
      if (MAC) {
         NativeCore core = NativeCore.get();
         if (core != null) {
            int want = vsync ? 1 : 0;

            int now;
            try {
               MethodHandle h = Linker.nativeLinker()
                  .downcallHandle(
                     core.lookup().find("thorium_mac_swap_interval").orElseThrow(), FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT)
                  );
               now = (int)h.invokeExact((int)want);
            } catch (Throwable var5) {
               Thorium.LOGGER.warn("Couldn't set the swap interval", var5);
               return;
            }

            swap = now < 0 ? "" : "VSync on the driver: " + (now == 0 ? "off" : "on") + (now == want ? "" : " (the driver refuses VSync off)");
            Thorium.LOGGER.info("[macos] swap interval {} (asked {})", now, want);
         }
      }
   }

   public static String summary() {
      return MAC ? swap : "";
   }
}
