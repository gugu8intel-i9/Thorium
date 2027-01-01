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

	/** With bench.audit: loads every class a mod changes, so a hook that no longer fits shows in the log. */
	private static final boolean AUDIT = Boolean.getBoolean("bench.audit");
	private static boolean audited;

	/** Start of each frame, from MinecraftMixin. */
	public static void frame() {
		long now = System.nanoTime();
		if (AUDIT && !audited) {
			audited = true;
			org.spongepowered.asm.mixin.MixinEnvironment.getCurrentEnvironment().audit();
			System.out.println("[audit] done; driver skips error checks: " + ((org.lwjgl.opengl.GL11C.glGetInteger(0x821E) & 8) != 0));
		}
		if (measuring && lastFrame != 0 && frameCount < frameNanos.length) frameNanos[frameCount++] = now - lastFrame;
		if (WHY && measuring) why(now - lastFrame);
		if (Stacks.ON && measuring && lastFrame != 0) Stacks.frame(lastFrame, now);
		if (lastFrame != 0) Ui.frame(now - lastFrame);
		lastFrame = now;
	}

	/** With bench.why: processor time each kind of thread used, in slow frames against the rest. */
	private static final boolean WHY = Boolean.getBoolean("bench.why");
	private static final java.util.Map<Long, Long> cpuLast = new java.util.HashMap<>();
	private static final java.util.List<java.util.Map<String, Double>> whyFrames = new java.util.ArrayList<>();

	private static final java.util.Map<Long, String> names = new java.util.HashMap<>();

	private static void why(long nanos) {
		java.util.Map<String, Double> m = new java.util.TreeMap<>();
		// schedstat: nanoseconds on a processor, for every thread of the process (Java, compiler, collector, drawing).
		for (java.io.File t : new java.io.File("/proc/self/task").listFiles()) {
			try {
				long id = Long.parseLong(t.getName());
				String[] st = java.nio.file.Files.readString(t.toPath().resolve("schedstat")).split(" ");
				long cpu = Long.parseLong(st[0]), wait = Long.parseLong(st[1]);
				String name = names.get(id);
				if (name == null) names.put(id, name = java.nio.file.Files.readString(t.toPath().resolve("comm")).trim().replaceAll("[-# ]*[0-9]+$", ""));
				if (id == ProcessHandle.current().pid()) name = "main";
				Long before = cpuLast.put(id, cpu), w0 = cpuLast.put(-id - 1000, wait);
				if (before == null) continue;
				m.merge(name, (cpu - before) / 1e6, Double::sum);
				m.merge(name + " (waiting)", (wait - w0) / 1e6, Double::sum);
			} catch (Exception e) {
				// the thread ended
			}
		}
		long gc = 0;
		for (var g : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) gc += g.getCollectionTime();
		Long g0 = cpuLast.put(-1L, gc);
		m.put("~gc pause", g0 == null ? 0 : (double) (gc - g0));
		long all = ((com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getProcessCpuTime();
		Long a0 = cpuLast.put(-2L, all);
		m.put("~whole program", a0 == null ? 0 : (all - a0) / 1e6);
		m.put("~frame ms", nanos / 1e6);
		whyFrames.add(m);
	}

	private static java.util.Map<String, Long> allocBefore;

	/** Bytes each kind of thread has allocated so far. */
	private static java.util.Map<String, Long> allocated() {
		var bean = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
		java.util.Map<String, Long> m = new java.util.TreeMap<>();
		long[] ids = bean.getAllThreadIds(), bytes = bean.getThreadAllocatedBytes(ids);
		var infos = bean.getThreadInfo(ids);
		for (int i = 0; i < ids.length; i++) if (infos[i] != null) m.merge(infos[i].getThreadName().replaceAll("[-# ]*[0-9]+.*", ""), bytes[i], Long::sum);
		return m;
	}

	private static void whyReport() {
		allocated().forEach((n, v) -> {
			double mb = (v - allocBefore.getOrDefault(n, 0L)) / 1048576.0;
			if (mb > 20) System.out.printf("[why] allocated by %-24s %.0f MB, %.2f MB a frame%n", n, mb, mb / frameCount);
		});
		if (whyFrames.size() < 40) return;
		var f = new java.util.ArrayList<>(whyFrames.subList(1, whyFrames.size()));
		f.sort(java.util.Comparator.comparingDouble(m -> -m.get("~frame ms")));
		int w = f.size() / 20;
		java.util.Set<String> names = new java.util.TreeSet<>();
		f.forEach(m -> names.addAll(m.keySet()));
		for (String n : names) {
			double slow = f.subList(0, w).stream().mapToDouble(m -> m.getOrDefault(n, 0.0)).average().orElse(0);
			double rest = f.subList(f.size() / 4, f.size() * 3 / 4).stream().mapToDouble(m -> m.getOrDefault(n, 0.0)).average().orElse(0);
			if (slow > 1.5 || rest > 1.5) System.out.printf("[why] %-32s slow %.1f middle %.1f%n", n, slow, rest);
		}
	}

	private static final double[] own = new double[1 << 20];
	private static int ownCount;

	/** Milliseconds Thorium's own work took in a frame (chunk updates, culling, draw lists). */
	public static void own(long nanos) {
		if (measuring && ownCount < own.length) own[ownCount++] = nanos / 1e6;
	}

	/** Chunk pieces Thorium has built so far. */
	private static long built() {
		try {
			Class<?> w = Class.forName("dev.thorium.world.ThoriumWorld");
			Object m = w.getMethod("manager").invoke(w.getField("INSTANCE").get(null));
			if (m instanceof java.util.Optional<?> o) m = o.orElseThrow();
			Object stats = m.getClass().getMethod("stats").invoke(m);
			return ((Number) stats.getClass().getMethod("built").invoke(stats)).longValue();
		} catch (Throwable e) {
			return 0;
		}
	}

	private static long builtBefore = -1;

	private static String ownReport() {
		if (ownCount == 0) return "";
		double[] f = java.util.Arrays.copyOf(own, ownCount);
		java.util.Arrays.sort(f);
		int n = f.length;
		double sum = 0;
		for (double v : f) sum += v;
		return String.format(java.util.Locale.ROOT, "%n[bench] FRAMES own work ms: mean %.2f median %.2f p90 %.2f p99 %.2f max %.1f, pieces built %d", sum / n, f[n / 2], f[n * 9 / 10], f[n * 99 / 100], f[n - 1], built() - builtBefore);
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
		Ui.start();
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

	/** With bench.practice: flies there and back first, so Java has finished compiling, then waits 20 s at the start. */
	private static final int PRACTICE = Integer.getInteger("bench.practice", 0);

	private static double flown(double since) {
		double t = since - (WARMUP - 20 - 2 * PRACTICE);
		if (PRACTICE > 0 && t > 0 && t < 2 * PRACTICE) return Math.min(t, 2 * PRACTICE - t);
		return Math.max(0, since - WARMUP);
	}

	static boolean running() {
		return measuring;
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
		if (Boolean.getBoolean("bench.free")) {
			// An ordinary join: the player stays where the world put them.
		} else if (Double.isNaN(this.y)) {
			// The saved player may be far away: go there first, or the land at the test spot never loads.
			mc.player.getAbilities().flying = true;
			mc.player.snapTo(X + 0.5, 140, Z + 0.5, YAW, PITCH);
		} else {
			mc.player.getAbilities().flying = true;
			mc.player.setDeltaMovement(0, 0, 0);
			mc.player.snapTo(X + 0.5 + (this.samples.size() >= 4 ? Integer.getInteger("bench.jump", 0) : 0) + flown((now - this.joined) / 1.0E9) * FLY, this.y, Z + 0.5,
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
						"gamerule advance_weather false", "gamerule random_tick_speed 0", "time set " + Integer.getInteger("bench.time", 6000), "weather clear", "kill @e[type=!player]"}) {
						server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd);
					}
				});
			}
		}
		if (since < WARMUP) {
			return;
		}
		GpuParts.INSTANCE.collect(true);
		if (!measuring) builtBefore = built();
		if (!measuring && WHY) allocBefore = allocated();
		measuring = true;
		if (System.getProperty("bench.command") != null && now - this.lastSample >= 1_000_000_000L && this.samples.size() == 1) {
			mc.player.connection.sendCommand(System.getProperty("bench.command").replace('_', ' '));
		}
		if (Boolean.getBoolean("bench.boat") && now - this.lastSample >= 1_000_000_000L && this.samples.size() == 1) {
			net.minecraft.server.MinecraftServer server = mc.getSingleplayerServer();
			server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "summon oak_boat " + (X - 1) + " 63.2 " + (Z + 2.5)));
		}
		if (Boolean.getBoolean("bench.edit") && now - this.lastSample >= 1_000_000_000L && (this.samples.size() == 3 || this.samples.size() == 8)) {
			boolean first = this.samples.size() == 3;
			net.minecraft.server.MinecraftServer server = mc.getSingleplayerServer();
			int py = (int) this.y;
			server.execute(() -> {
				for (String cmd : first ? new String[] {"fill " + (X - 14) + " " + (py - 2) + " " + (Z + 14) + " " + (X + 2) + " " + (py + 5) + " " + (Z + 14) + " gold_block",
					"setblock " + (X - 6) + " " + (py + 2) + " " + (Z + 13) + " glowstone"} : new String[] {"fill " + (X - 10) + " " + py + " " + (Z + 14) + " " + (X - 2) + " " + (py + 3) + " " + (Z + 14) + " air"})
					server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd);
			});
		}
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
			if (WHY) whyReport();
			if (Stacks.ON) Stacks.report();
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
