package dev.thorium.client.hud;

import dev.thorium.client.Lettering;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;

/** Lines of text. They are worked out ten times a second, not every frame. */
public class TextHud extends HudItem {
   private static final long REFRESH_MS = 100;
   private static final int PAD = 7;
   private static final int PAD_TOP = 3;
   private static final int RADIUS = 7;
   private static final int LINE = 10;
   private final Function<Minecraft, List<String>> text;
   private final List<String> example;
   private List<String> lines = List.of();
   private int width;
   private long next;

   /** An empty list hides it; the editor then shows the example. */
   public TextHud(String id, String name, String about, Place place, String example, Function<Minecraft, List<String>> text) {
      super(id, name, about, place);
      this.text = text;
      this.example = List.of(example.split("\n"));
   }

   @Override
   protected void refresh(Minecraft mc, boolean preview) {
      long now = Util.getMillis();
      if (now < this.next && !(preview && this.lines.isEmpty())) {
         return;
      }
      this.next = now + REFRESH_MS;
      this.lines = mc.player == null ? List.of() : this.text.apply(mc);
      if (preview && this.lines.isEmpty()) {
         this.lines = this.example;
      }
      int widest = 0;
      for (String line : this.lines) {
         widest = Math.max(widest, Lettering.width(mc.font, line));
      }
      this.width = widest + 2 * PAD;
   }

   @Override
   protected boolean visible(Minecraft mc) {
      return !this.lines.isEmpty();
   }

   @Override
   public int width() {
      return this.width;
   }

   @Override
   public int height() {
      return this.lines.size() * LINE + 2 * PAD_TOP - 2;
   }

   @Override
   protected void draw(GuiGraphicsExtractor g, Minecraft mc) {
      this.pane(g, 0, 0, this.width(), this.height(), RADIUS);
      int y = PAD_TOP;
      for (String line : this.lines) {
         this.text(g, mc, line, PAD, y, this.textColour.get());
         y += LINE;
      }
   }
}
