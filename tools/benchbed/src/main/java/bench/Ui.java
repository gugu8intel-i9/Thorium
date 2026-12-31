package bench;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;

/** With bench.ui=file: plays keys and mouse moves from a file through the game's own input handlers, with pictures. One step each tick. */
final class Ui {
	private static List<String> steps;
	private static int at, wait;

	static void start() {
		String file = System.getProperty("bench.ui");
		if (file == null) return;
		try { steps = Files.readAllLines(Path.of(file)); } catch (Exception e) { throw new RuntimeException(e); }
		ClientTickEvents.END_CLIENT_TICK.register(Ui::tick);
	}

	private static void tick(Minecraft mc) {
		if (mc.gui.overlay() != null || Boolean.parseBoolean(System.getProperty("bench.uiWorld", "true")) && (mc.player == null || Bench.running() == false)) return;
		if (wait > 0) { wait--; return; }
		if (at >= steps.size()) return;
		String[] s = steps.get(at++).trim().split(" ");
		long window = mc.getWindow().handle();
		double scale = mc.getWindow().getGuiScale();
		try {
			switch (s[0]) {
				case "wait" -> wait = Integer.parseInt(s[1]);
				case "key" -> { key(mc, window, s[1], 1); key(mc, window, s[1], 0); }
				case "down" -> key(mc, window, s[1], 1);
				case "up" -> key(mc, window, s[1], 0);
				case "move" -> move(mc, window, Double.parseDouble(s[1]) * scale, Double.parseDouble(s[2]) * scale);
				case "press" -> mc.mouseHandler.onButton(window, new MouseButtonInfo(Integer.parseInt(s[1]), 0), 1);
				case "release" -> mc.mouseHandler.onButton(window, new MouseButtonInfo(Integer.parseInt(s[1]), 0), 0);
				case "scroll" -> mc.mouseHandler.onScroll(window, 0, Double.parseDouble(s[1]));
				case "type" -> { for (char c : s[1].replace('_', ' ').toCharArray()) mc.keyboardHandler.charTyped(window, new CharacterEvent(c)); }
				case "cmd" -> mc.player.connection.sendCommand(String.join(" ", java.util.Arrays.copyOfRange(s, 1, s.length)));
				case "say" -> mc.gui.hud.getChat().addClientSystemMessage(net.minecraft.network.chat.Component.literal(String.join(" ", java.util.Arrays.copyOfRange(s, 1, s.length))));
				case "shot" -> new ProcessBuilder("import", "-window", "root", System.getProperty("bench.shots") + "/" + s[1] + ".png").start().waitFor();
				case "log" -> System.out.println("[ui] yaw " + mc.player.getYRot() + " pitch " + mc.player.getXRot() + " screen " + mc.gui.screen() + " sprint " + mc.player.isSprinting());
				case "stop" -> mc.stop();
				default -> { }
			}
		} catch (Exception e) { System.out.println("[ui] failed " + String.join(" ", s) + " " + e); }
	}

	private static double x, y;

	private static void move(Minecraft mc, long window, double nx, double ny) {
		mc.mouseHandler.onMove(window, nx, ny, nx - x, ny - y);
		x = nx; y = ny;
	}

	private static void key(Minecraft mc, long window, String name, int action) throws Exception {
		int code = InputConstants.class.getField("KEY_" + name).getInt(null);
		mc.keyboardHandler.keyPress(window, action, new KeyEvent(code, code, 0, false));
	}
}
