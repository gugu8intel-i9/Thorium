package dev.thorium;

import dev.thorium.client.ThoriumClient;
import dev.thorium.misc.SmoothFrames;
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
    ThoriumCommands.register();
    ThoriumClient.init();
    SmoothFrames.init();
  }
}
