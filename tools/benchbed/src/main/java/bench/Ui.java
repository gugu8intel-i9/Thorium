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
public final class Ui {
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
		if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.LevelLoadingScreen) return;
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
				case "set" -> { // set <setting> <true|false|number>: one of Thorium's own settings
					Object config = Class.forName("dev.thorium.config.ThoriumConfig").getMethod("get").invoke(null);
					var field = config.getClass().getField(s[1]);
					if (field.getType() == boolean.class) field.setBoolean(config, Boolean.parseBoolean(s[2])); else field.setInt(config, Integer.parseInt(s[2]));
				}
				case "fps" -> { // fps <label>: how fast the game drew since the last one, and how steady that was
					double[] ms = java.util.Arrays.stream(frames, 0, frameCount).mapToDouble(n -> n / 1e6).sorted().toArray();
					double sum = java.util.Arrays.stream(ms).sum();
					if (ms.length > 0) System.out.printf("[fps] %s %.1f fps, median %.1f ms, p95 %.1f ms, slowest %.1f ms%n", s[1], 1000 * ms.length / sum, ms[ms.length / 2], ms[ms.length * 95 / 100], ms[ms.length - 1]);
					frameCount = 0;
				}
				case "prep" -> { // prep <label>: what preparing the world's models took since the last one
					System.out.printf("[prep] %s %.1f us a frame over %d frames%n", s[1], prepNanos / 1e3 / Math.max(1, prepFrames), prepFrames);
					prepNanos = 0; prepFrames = 0;
				}
				case "sound" -> { // sound <blocks away> <how many>: what became of that many sounds
					var counts = new java.util.TreeMap<String, Integer>();
					for (int i = 0; i < Integer.parseInt(s[2]); i++) {
						var sound = new net.minecraft.client.resources.sounds.SimpleSoundInstance(net.minecraft.sounds.SoundEvents.ITEM_PICKUP, net.minecraft.sounds.SoundSource.MASTER, 1, 1, net.minecraft.util.RandomSource.create(), mc.player.getX() + Double.parseDouble(s[1]), mc.player.getY(), mc.player.getZ());
						counts.merge(mc.getSoundManager().play(sound).toString(), 1, Integer::sum);
					}
					System.out.println("[sound] " + s[1] + " blocks away: " + counts);
				}
				case "say" -> mc.gui.hud.getChat().addClientSystemMessage(net.minecraft.network.chat.Component.literal(String.join(" ", java.util.Arrays.copyOfRange(s, 1, s.length))));
				case "shot" -> new ProcessBuilder("import", "-window", "root", System.getProperty("bench.shots") + "/" + s[1] + ".png").start().waitFor();
				case "log" -> System.out.println("[ui] yaw " + mc.player.getYRot() + " pitch " + mc.player.getXRot() + " screen " + mc.gui.screen() + " sprint " + mc.player.isSprinting());
				case "stop" -> mc.stop();
				default -> { }
			}
		} catch (Exception e) { System.out.println("[ui] failed " + String.join(" ", s) + " " + e); }
	}

	private static final long[] frames = new long[100_000];
	private static int frameCount;

	static void frame(long nanos) { if (frameCount < frames.length) frames[frameCount++] = nanos; }

	private static long prepNanos;
	private static int prepFrames;

	public static void prepared(long nanos) { prepNanos += nanos; prepFrames++; }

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
