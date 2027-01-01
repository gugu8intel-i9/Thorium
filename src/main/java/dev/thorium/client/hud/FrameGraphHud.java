package dev.thorium.client.hud;

import dev.thorium.client.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The time each of the last frames took, so stutters are visible. */
public final class FrameGraphHud extends HudItem {
   private static final int FRAMES = 100;
   private static final int HEIGHT = 28;
   private static final int PAD = 6;
   private static final float SMOOTH_MS = 1000.0F / 60.0F;
   private static final float ROUGH_MS = 1000.0F / 30.0F;
   private final Setting.Slider top = this.add(new Setting.Slider("Tallest bar", 20, 200, 50, " ms"));
   private final float[] millis = new float[FRAMES];
   private int next;
   private long last;

   public FrameGraphHud() {
      super("framegraph", "Frame graph", "How long each frame takes; spikes are stutters", new Place(2, 2, 4, 4));
   }

   @Override
   protected void refresh(Minecraft mc, boolean preview) {
      long now = System.nanoTime();
      this.millis[this.next] = Math.min((now - this.last) / 1.0E6F, 1000.0F);
      this.next = (this.next + 1) % FRAMES;
      this.last = now;
   }

   @Override
   public int width() {
      return FRAMES + 2 * PAD;
   }

   @Override
   public int height() {
      return HEIGHT + 2 * PAD;
   }

   @Override
   protected void draw(GuiGraphicsExtractor g, Minecraft mc) {
      this.pane(g, 0, 0, this.width(), this.height(), 8);
      // Neighbours of the same height and colour go into one rectangle.
      int start = 0;
      int height = this.bar(0);
      int colour = this.colour(0);
      for (int i = 1; i <= FRAMES; i++) {
         int h = i < FRAMES ? this.bar(i) : -1;
         int c = i < FRAMES ? this.colour(i) : 0;
         if (h != height || c != colour) {
            g.fill(PAD + start, PAD + HEIGHT - height, PAD + i, PAD + HEIGHT, colour & 0x55FFFFFF);
            g.fill(PAD + start, PAD + HEIGHT - height, PAD + i, PAD + HEIGHT - height + 1, colour);
            start = i;
            height = h;
            colour = c;
         }
      }
   }

   private float at(int i) {
      return this.millis[(this.next + i) % FRAMES];
   }

   private int bar(int i) {
      return Math.clamp((int)(this.at(i) * HEIGHT / this.top.get()), 1, HEIGHT);
   }

   private int colour(int i) {
      float ms = this.at(i);
      return ms <= SMOOTH_MS ? 0xE08DF0A6 : ms <= ROUGH_MS ? 0xE0FFD479 : 0xE0FF8A8A;
   }
}
