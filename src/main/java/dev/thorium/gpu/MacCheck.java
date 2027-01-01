package dev.thorium.gpu;

import dev.thorium.Thorium;
import dev.thorium.nativebridge.NativeCore;
import dev.thorium.nativebridge.NativeLibrary;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import net.minecraft.util.Util;
import net.minecraft.util.Util.OS;

/** Finds out whether macOS itself is holding the frame rate back. */
public final class MacCheck {
  private static final boolean MAC = Util.getPlatform() == OS.OSX;
  private static String swap = "";
  private static String note = "";

  private MacCheck() {}

  /** On macOS the driver can ignore Minecraft's VSync setting, so this sets and reads it there. */
  public static void afterSwapInterval(boolean vsync) {
    if (!MAC || NativeCore.get() == null) {
      return;
    }
    int want = vsync ? 1 : 0;
    int now = driverInterval(want);
    Thorium.LOGGER.info("[macos] swap interval {} (asked {})", now, want);
    if (now < 0) {
      swap = "";
      note = "";
      return;
    }
    swap = "VSync on the driver: " + (now == 0 ? "off" : "on");
    note = now == 0 ? " VSync off" : " VSync on";
    if (now != want) {
      swap += " (the driver refuses VSync " + (vsync ? "on)" : "off)");
      note += " (forced by the driver)";
    }
  }

  private static int driverInterval(int want) {
    MethodHandle set =
        NativeLibrary.link(
            "thorium_mac_swap_interval",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
    return NativeLibrary.call(() -> (int) set.invokeExact(want));
  }

  /** What the driver really does, for F3; empty off macOS. */
  public static String vsyncNote() {
    return note;
  }

  /** What was found, for the F3 screen. */
  public static String summary() {
    return swap;
  }
}
