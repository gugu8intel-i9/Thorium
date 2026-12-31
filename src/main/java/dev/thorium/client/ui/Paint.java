package dev.thorium.client.ui;

import dev.thorium.client.Profiles;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The colours of the Thorium menu and the few shapes it is made of. */
final class Paint {
   static final int[] ACCENTS = {0xFF2F7FF0, 0xFF12A08C, 0xFF3C9F45, 0xFFD9730D, 0xFFD63F57, 0xFFC04496, 0xFF8257E0, 0xFF6B7684};
   private static final String CUT = "...";

   private Paint() {
   }

   static int accent() {
      return ACCENTS[Math.floorMod(Profiles.accent(), ACCENTS.length)];
   }

   static int panel() {
      return Profiles.light() ? 0xF5F3F4F6 : 0xF0171A1F;
   }

   static int side() {
      return Profiles.light() ? 0xFFE4E7EB : 0xFF101216;
   }

   static int card() {
      return Profiles.light() ? 0xFFFFFFFF : 0xFF22262D;
   }

   static int cardHover() {
      return Profiles.light() ? 0xFFE9F0FB : 0xFF2C323B;
   }

   static int text() {
      return Profiles.light() ? 0xFF1B1F24 : 0xFFF2F4F7;
   }

   static int faint() {
      return Profiles.light() ? 0xFF5A636E : 0xFFA3ACB8;
   }

   static int track() {
      return Profiles.light() ? 0xFFB9C0C9 : 0xFF454C57;
   }

   /** A rectangle with its corner pixels left out. */
   static void box(GuiGraphicsExtractor g, int x, int y, int width, int height, int colour) {
      g.fill(x + 1, y, x + width - 1, y + 1, colour);
      g.fill(x, y + 1, x + width, y + height - 1, colour);
      g.fill(x + 1, y + height - 1, x + width - 1, y + height, colour);
   }

   static void text(GuiGraphicsExtractor g, Font font, String text, int x, int y, int colour) {
      g.text(font, text, x, y, colour, false);
   }

   static void middle(GuiGraphicsExtractor g, Font font, String text, int x, int y, int colour) {
      g.text(font, text, x - font.width(text) / 2, y, colour, false);
   }

   static String fit(Font font, String text, int width) {
      return font.width(text) <= width ? text : font.plainSubstrByWidth(text, width - font.width(CUT)) + CUT;
   }
}
