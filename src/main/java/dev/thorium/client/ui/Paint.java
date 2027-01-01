package dev.thorium.client.ui;

import dev.thorium.client.Glass;
import dev.thorium.client.Lettering;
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

   /** The big pane the menu sits on. */
   static int panel() {
      return Profiles.light() ? 0xB8F2F5FA : 0xAD10151C;
   }

   static int card() {
      return Profiles.light() ? 0x8CFFFFFF : 0x17FFFFFF;
   }

   static int cardHover() {
      return Profiles.light() ? 0xD9FFFFFF : 0x2EFFFFFF;
   }

   static int text() {
      return Profiles.light() ? 0xFF1B1F24 : 0xFFF7F9FC;
   }

   static int faint() {
      return Profiles.light() ? 0xFF4A535E : 0xFFCBD3DD;
   }

   static int track() {
      return Profiles.light() ? 0x40101820 : 0x38FFFFFF;
   }

   static void card(GuiGraphicsExtractor g, int x, int y, int width, int height, boolean hover) {
      Glass.card(g, x, y, width, height, 8, hover ? cardHover() : card());
   }

   static void text(GuiGraphicsExtractor g, Font font, String text, int x, int y, int colour) {
      Lettering.draw(g, font, text, x, y, colour, false);
   }

   static void middle(GuiGraphicsExtractor g, Font font, String text, int x, int y, int colour) {
      text(g, font, text, x - Lettering.width(font, text) / 2, y, colour);
   }

   static String fit(Font font, String text, int width) {
      if (Lettering.width(font, text) <= width) {
         return text;
      }
      int end = text.length();
      while (end > 0 && Lettering.width(font, text.substring(0, end) + CUT) > width) {
         end--;
      }
      return text.substring(0, end).stripTrailing() + CUT;
   }
}
