package dev.thorium;

import dev.thorium.client.ThoriumClient;
import dev.thorium.config.ThoriumConfig;
import dev.thorium.misc.ThoriumCommands;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Where the game starts Thorium. */
public final class Thorium implements ClientModInitializer {
  public static final String MOD_ID = "thorium";
  public static final Logger LOGGER = LoggerFactory.getLogger("Thorium");

  @Override
  public void onInitializeClient() {
    ThoriumConfig.load();
    ThoriumCommands.register();
    ThoriumClient.init();
  }
}
