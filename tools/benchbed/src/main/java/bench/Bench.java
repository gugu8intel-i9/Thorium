package bench;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.levelgen.Heightmap;

/** Renderer-neutral benchmark: pins the camera, then logs the frame rate once a second and stops the game. */
public final class Bench implements ClientModInitializer {
	private static final int X = Integer.getInteger("bench.x", 0);
	private static final int Z = Integer.getInteger("bench.z", 0);
	private static final float YAW = Float.parseFloat(System.getProperty("bench.yaw", "30"));
	private static final float PITCH = Float.parseFloat(System.getProperty("bench.pitch", "10"));
	private static final int WARMUP = Integer.getInteger("bench.warmup", 60);
	private static final int SECONDS = Integer.getInteger("bench.seconds", 30);
	private long joined;
	private long lastSample;
	private double y = Double.NaN;
	private final java.util.List<Integer> samples = new java.util.ArrayList<>();
	private boolean done;
	private boolean creating;
	private int freezes;
	/** With bench.fly: blocks a second along x while measuring, over land a first flight already generated. */
	private static final double FLY = Double.parseDouble(System.getProperty("bench.fly", "0"));
	private static long[] frameNanos = new long[1 << 20];
	private static int frameCount;
	private static long lastFrame;
	private static boolean measuring;

	/** Start of each frame, from MinecraftMixin. */
	public static void frame() {
		long now = System.nanoTime();
		if (measuring && lastFrame != 0 && frameCount < frameNanos.length) frameNanos[frameCount++] = now - lastFrame;
		lastFrame = now;
	}

	private static final double[] own = new double[1 << 20];
	private static int ownCount;

	/** Milliseconds Thorium's own work took in a frame (chunk updates, culling, draw lists). */
	public static void own(long nanos) {
		if (measuring && ownCount < own.length) own[ownCount++] = nanos / 1e6;
	}

	private static String ownReport() {
		if (ownCount == 0) return "";
		double[] f = java.util.Arrays.copyOf(own, ownCount);
		java.util.Arrays.sort(f);
		int n = f.length;
		double sum = 0;
		for (double v : f) sum += v;
		return String.format(java.util.Locale.ROOT, "%n[bench] FRAMES own work ms: mean %.2f median %.2f p90 %.2f p99 %.2f max %.1f", sum / n, f[n / 2], f[n * 9 / 10], f[n * 99 / 100], f[n - 1]);
	}

	private static String frameReport() {
		long[] f = java.util.Arrays.copyOf(frameNanos, frameCount);
		java.util.Arrays.sort(f);
		int n = f.length;
		if (n < 20) return "[bench] FRAMES too few";
		double sum = 0, worst = 0;
		for (long v : f) sum += v;
		int w = Math.max(1, n / 100);
		for (int i = n - w; i < n; i++) worst += f[i];
		double median = f[n / 2] / 1e6;
		int hitches = 0;
		for (long v : f) if (v / 1e6 > median * 2) hitches++;
		return String.format(java.util.Locale.ROOT, "[bench] FRAMES n %d fps %.1f low1 %.1f median %.2f p95 %.2f p99 %.2f max %.1f hitches %d",
			n, n / (sum / 1e9), w / (worst / 1e9), median, f[n * 95 / 100] / 1e6, f[n * 99 / 100] / 1e6, f[n - 1] / 1e6, hitches);
	}

	@Override
	public void onInitializeClient() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> this.tick(mc));
	}

	/** With bench.turn: looks backwards first, then almost the right way, and faces the measured view 2 s into measuring. */
	private static float turn(double since) {
		if (Boolean.getBoolean("bench.spin")) return (float)(since * 40 % 360); // looks around, 40 degrees a second
		if (!Boolean.getBoolean("bench.turn")) return 0;
		return since < WARMUP - 8 ? 180 : since < WARMUP + 2 ? 9.5F : 0;
	}

	/** With bench.sky: these times of day, facing west and then east, a few seconds each; prints when to take a picture. */
	private static final int[] SKY_TIMES = {1000, 6000, 10000, 11700, 12500, 14000, 18000, 23000};
	private static final boolean SKY = Boolean.getBoolean("bench.sky");
	private int skyTime = -1;

	private void sky(Minecraft mc) {
		int step = this.samples.size() / 7, part = this.samples.size() % 7;
		if (step >= SKY_TIMES.length) return;
		if (step != this.skyTime) {
			this.skyTime = step;
			net.minecraft.server.MinecraftServer server = mc.getSingleplayerServer();
			server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set " + SKY_TIMES[step]));
		}
		if (part == 3 || part == 6) System.out.println("[sky] shot " + SKY_TIMES[step] + (part == 3 ? "w" : "e"));
	}

	private void tick(Minecraft mc) {
		String create = System.getProperty("bench.create");
		if (create != null && mc.level == null && !this.creating && mc.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen title) {
			this.creating = true;
			mc.createWorldOpenFlows().createFreshLevel("benchworld",
				new net.minecraft.world.level.LevelSettings("benchworld", net.minecraft.world.level.GameType.CREATIVE,
					new net.minecraft.world.level.LevelSettings.DifficultySettings(net.minecraft.world.Difficulty.PEACEFUL, false, false), true,
					net.minecraft.world.level.WorldDataConfiguration.DEFAULT),
				new net.minecraft.world.level.levelgen.WorldOptions(Long.parseLong(create), true, false),
				net.minecraft.world.level.levelgen.presets.WorldPresets::createNormalWorldDimensions, title);
		}
		if (mc.player == null || mc.level == null || this.done) {
			return;
		}
		long now = System.nanoTime();
		if (this.joined == 0) {
			this.joined = now;
		}
		if (Double.isNaN(this.y) || now - this.joined < 20_000_000_000L) {
			int top = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, X, Z);
			if (top > mc.level.getMinY() + 1) {
				this.y = Integer.getInteger("bench.y", top + 3);
			}
		}
		if (Double.isNaN(this.y)) {
			// The saved player may be far away: go there first, or the land at the test spot never loads.
			mc.player.getAbilities().flying = true;
			mc.player.snapTo(X + 0.5, 140, Z + 0.5, YAW, PITCH);
		} else {
			mc.player.getAbilities().flying = true;
			mc.player.setDeltaMovement(0, 0, 0);
			mc.player.snapTo(X + 0.5 + Math.max(0, (now - this.joined) / 1.0E9 - WARMUP) * FLY, this.y, Z + 0.5,
				SKY ? (this.samples.size() % 7 < 4 ? 90 : 270) : YAW + turn((now - this.joined) / 1.0E9), PITCH);
		}
		double since = (now - this.joined) / 1.0E9;
		// A repeatable scene: noon, clear sky, no mobs, no random block changes. Entities that load with chunks are
		// removed again just before measuring.
		if (since > 5 && this.freezes == 0 || since > WARMUP - 3 && this.freezes == 1) {
			this.freezes++;
			net.minecraft.server.MinecraftServer server = mc.getSingleplayerServer();
			if (server != null) {
				server.execute(() -> {
					for (String cmd : new String[] {"gamerule spawn_mobs false", "gamerule spawn_monsters false", "gamerule advance_time false",
						"gamerule advance_weather false", "gamerule random_tick_speed 0", "time set 6000", "weather clear", "kill @e[type=!player]"}) {
						server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd);
					}
				});
			}
		}
		if (since < WARMUP) {
			return;
		}
		GpuParts.INSTANCE.collect(true);
		measuring = true;
		if (now - this.lastSample >= 1_000_000_000L) {
			this.lastSample = now;
			this.samples.add(mc.getFps());
			System.out.println("[bench] second " + this.samples.size() + " fps " + mc.getFps());
			if (this.samples.size() == 1) System.out.println("[bench] CAMERA at " + mc.gameRenderer.mainCamera().position() + " player " + mc.player.position() + " asked y " + this.y + " under water " + mc.player.isUnderWater() + " surface " + mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, X, Z));
			if (SKY) this.sky(mc);
			if (Boolean.getBoolean("bench.f3") && this.samples.size() == 1) mc.debugEntries.setOverlayVisible(true);
		}
		if (this.samples.size() >= SECONDS) {
			this.done = true;
			measuring = false;
			System.out.println(frameReport() + ownReport());
			// The first sample can straddle the warmup edge.
			java.util.List<Integer> s = this.samples.subList(1, this.samples.size());
			double avg = s.stream().mapToInt(Integer::intValue).average().orElse(0);
			int min = s.stream().mapToInt(Integer::intValue).min().orElse(0);
			System.out.println("[bench] RESULT avg " + String.format(java.util.Locale.ROOT, "%.1f", avg) + " min " + min + " samples " + s);
			if (GpuParts.ACTIVE) {
				System.out.println(GpuParts.INSTANCE.report());
			}
			mc.stop();
		}
	}
}
