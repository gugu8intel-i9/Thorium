package dev.thorium.client.hud;

import dev.thorium.client.Setting;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/** Potion effects with their names and the time left. */
public final class EffectsHud extends HudItem {
   private static final int ICON = 18;
   private static final int ROW = 22;
   private static final int ENDING_TICKS = 200;
   private static final int ENDING = 0xFFFF5C5C;
   private static final List<MobEffectInstance> EXAMPLE = List.of(
      new MobEffectInstance(MobEffects.SPEED, 1200, 1), new MobEffectInstance(MobEffects.NIGHT_VISION, 3600)
   );
   private final Setting.Toggle names = this.add(new Setting.Toggle("Names", true));
   public final Setting.Toggle hideVanilla = this.add(new Setting.Toggle("Hide Minecraft's icons", true));
   private List<MobEffectInstance> effects = List.of();
   private int width;

   public EffectsHud() {
      super("effects", "Potion effects", "Active effects with the time left", new Place(0, 0, 4, 60));
   }

   @Override
   protected void refresh(Minecraft mc, boolean preview) {
      List<MobEffectInstance> found = new ArrayList<>();
      if (mc.player != null) {
         for (MobEffectInstance effect : mc.player.getActiveEffects()) {
            if (effect.showIcon()) {
               found.add(effect);
            }
         }
      }
      found.sort(Comparator.comparingInt(MobEffectInstance::getDuration));
      this.effects = preview && found.isEmpty() ? EXAMPLE : found;
      int widest = 0;
      for (MobEffectInstance effect : this.effects) {
         widest = Math.max(widest, Math.max(mc.font.width(time(effect)), this.names.get() ? mc.font.width(name(effect)) : 0));
      }
      this.width = ICON + 8 + widest;
   }

   private static String name(MobEffectInstance effect) {
      String name = I18n.get(effect.getDescriptionId());
      return effect.getAmplifier() == 0 ? name : name + " " + (effect.getAmplifier() + 1);
   }

   private static String time(MobEffectInstance effect) {
      if (effect.isInfiniteDuration()) {
         return "Forever";
      }
      int seconds = effect.getDuration() / 20;
      return String.format("%d:%02d", seconds / 60, seconds % 60);
   }

   @Override
   protected boolean visible(Minecraft mc) {
      return !this.effects.isEmpty();
   }

   @Override
   public int width() {
      return this.width;
   }

   @Override
   public int height() {
      return ROW * this.effects.size();
   }

   @Override
   protected void draw(GuiGraphicsExtractor g, Minecraft mc) {
      g.fill(0, 0, this.width(), this.height(), this.backColour.get());
      int y = 2;
      for (MobEffectInstance effect : this.effects) {
         g.blitSprite(GuiPipeline.TEXTURED, Hud.getMobEffectSprite(effect.getEffect()), 2, y, ICON, ICON);
         boolean ending = !effect.isInfiniteDuration() && effect.getDuration() < ENDING_TICKS;
         int timeY = y + 5;
         if (this.names.get()) {
            g.text(mc.font, name(effect), ICON + 5, y, this.textColour.get(), this.shadow.get());
            timeY = y + 10;
         }
         g.text(mc.font, time(effect), ICON + 5, timeY, ending ? ENDING : 0xFFB8B8B8, this.shadow.get());
         y += ROW;
      }
   }
}
