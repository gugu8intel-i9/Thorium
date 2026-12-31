package dev.thorium.client;

/** How far the view is zoomed in right now; 1 is not at all. */
public final class ZoomState {
   private static final float EASE_PER_SECOND = 14.0F;
   private static final float STEP = 1.15F;
   private static final float MAX = 30.0F;
   private static float current = 1.0F;
   private static float scrolled = 1.0F;
   private static boolean held;
   private static long last;

   private ZoomState() {
   }

   /** Moves toward the wanted zoom; called for each frame. */
   public static float update() {
      boolean now = ThoriumClient.zoomHeld();
      if (now != held) {
         held = now;
         scrolled = 1.0F;
      }
      if (!held && current == 1.0F) {
         return 1.0F;
      }
      float target = held ? Math.clamp(Features.ZOOM.amount.get() * scrolled, 1.0F, MAX) : 1.0F;
      long time = System.nanoTime();
      float seconds = Math.min((time - last) / 1.0E9F, 0.1F);
      last = time;
      if (Features.ZOOM.smooth.get()) {
         current += (target - current) * (1.0F - (float)Math.exp(-EASE_PER_SECOND * seconds));
         if (Math.abs(current - target) < 0.005F * target) {
            current = target;
         }
      } else {
         current = target;
      }
      return current;
   }

   public static double mouse() {
      return current == 1.0F || !Features.ZOOM.slowMouse.get() ? 1.0 : 1.0 / current;
   }

   /** True if the wheel changed the zoom, so it shouldn't also change the hotbar slot. */
   public static boolean scroll(double amount) {
      if (!ThoriumClient.zoomHeld() || !Features.ZOOM.scroll.get() || amount == 0.0) {
         return false;
      }
      float base = Features.ZOOM.amount.get();
      scrolled = Math.clamp(scrolled * (amount > 0.0 ? STEP : 1.0F / STEP), 1.0F / base, MAX / base);
      return true;
   }
}
