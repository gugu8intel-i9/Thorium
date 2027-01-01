package dev.thorium.compat;

import dev.thorium.config.ThoriumOptionsScreen;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Thorium's page in Sodium's settings. */
public final class SodiumOptions implements ConfigEntryPoint {
  @Override
  public void registerConfigLate(ConfigBuilder builder) {
    builder
        .registerOwnModOptions()
        .addPage(
            builder
                .createExternalPage()
                .setName(Component.translatable("thorium.options.title"))
                .setScreenConsumer(parent ->
                    Minecraft.getInstance()
                        .gui
                        .setScreen(
                            new ThoriumOptionsScreen(parent, Minecraft.getInstance().options))));
  }
}
