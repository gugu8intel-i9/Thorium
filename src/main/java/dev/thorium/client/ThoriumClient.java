package dev.thorium.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.thorium.Thorium;
import dev.thorium.client.hud.HudItem;
import dev.thorium.client.ui.HudEditorScreen;
import dev.thorium.client.ui.MenuScreen;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;

/** The client side of Thorium: the menu, the on-screen displays and the small extras. */
public final class ThoriumClient {
  private static final KeyMapping.Category KEYS = KeyMapping.Category.register(id("client"));
  private static final KeyMapping MENU =
      new KeyMapping("thorium.key.menu", InputConstants.KEY_RSHIFT, KEYS);
  private static final KeyMapping ZOOM =
      new KeyMapping("thorium.key.zoom", InputConstants.KEY_C, KEYS);
  private static final List<Feature> FEATURES = new ArrayList<>();
  private static HudItem[] shown = {};

  private ThoriumClient() {}

  static Identifier id(String path) {
    return Identifier.fromNamespaceAndPath(Thorium.MOD_ID, path);
  }

  public static void init() {
    FEATURES.addAll(Huds.ALL);
    FEATURES.addAll(
        List.of(
            Features.ZOOM,
            Features.SPRINT,
            Features.FULLBRIGHT,
            Features.TIME,
            Features.WEATHER,
            Features.CROSSHAIR,
            Features.OUTLINE,
            Features.LOW_FIRE,
            Features.CLEAN,
            Features.OWN_NAME,
            Features.GLASS_BARS,
            Features.GLASS_MENUS,
            Features.CHAT));
    Profiles.load();
    KeyMappingHelper.registerKeyMapping(MENU);
    KeyMappingHelper.registerKeyMapping(ZOOM);
    ClientTickEvents.END_CLIENT_TICK.register(ThoriumClient::tick);
    ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Profiles.save());
    AttackEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
      if (level.isClientSide()) {
        Combat.hit(player, target);
      }
      return InteractionResult.PASS;
    });
    HudElementRegistry.attachElementBefore(
        VanillaHudElements.CHAT, id("hud"), ThoriumClient::drawHud);
    hide(VanillaHudElements.SCOREBOARD, Features.CLEAN.scoreboard);
    hide(VanillaHudElements.BOSS_BAR, Features.CLEAN.bossBars);
    HudElementRegistry.replaceElement(
        VanillaHudElements.MOB_EFFECTS,
        original ->
            g -> {
              if (!Huds.EFFECTS.on() || !Huds.EFFECTS.hideVanilla.get()) {
                original.extractRenderState(g);
              }
            });
    ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> addButton(mc, screen));
  }

  private static void hide(Identifier part, Setting.Toggle hidden) {
    HudElementRegistry.replaceElement(
        part,
        original ->
            (HudElement)
                g -> {
                  if (!Features.CLEAN.on() || !hidden.get()) {
                    original.extractRenderState(g);
                  }
                });
  }

  private static void addButton(Minecraft mc, Screen screen) {
    if (screen instanceof TitleScreen
        || (screen instanceof PauseScreen pause && pause.showsPauseMenu())) {
      Screens.getWidgets(screen)
          .add(
              Button.builder(
                      Component.translatable("thorium.menu.button"),
                      b -> mc.gui.setScreen(new MenuScreen(screen)))
                  .bounds(4, 4, 70, 20)
                  .build());
    }
  }

  public static List<Feature> features() {
    return FEATURES;
  }

  public static List<HudItem> huds() {
    return Huds.ALL;
  }

  /** Something was switched on or off. */
  static void changed() {
    shown = Huds.ALL.stream().filter(Feature::on).toArray(HudItem[]::new);
  }

  private static void tick(Minecraft mc) {
    while (MENU.consumeClick()) {
      mc.gui.setScreen(new MenuScreen(null));
    }
    Combat.tick(mc);
    if (mc.player != null && mc.gui.screen() == null && Profiles.welcome()) {
      mc.gui
          .hud
          .getChat()
          .addClientSystemMessage(
              Component.translatable("thorium.welcome", MENU.getTranslatedKeyMessage()));
    }
  }

  private static void drawHud(GuiGraphicsExtractor g) {
    Minecraft mc = Minecraft.getInstance();
    if (shown.length == 0
        || mc.gui.hud.isHidden()
        || mc.gui.hud.getDebugOverlay().showDebugScreen()
        || mc.gui.screen() instanceof HudEditorScreen) {
      return;
    }
    for (HudItem item : shown) {
      item.show(g, mc, false);
    }
  }

  public static boolean isMenuKey(KeyEvent event) {
    return MENU.matches(event);
  }

  public static boolean zoomHeld() {
    return Features.ZOOM.on() && ZOOM.isDown();
  }
}
