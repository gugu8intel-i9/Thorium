package bench;

import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.util.profiling.metrics.MetricCategory;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

/** GPU time per part of the frame (elapsed-time queries cut at the game's profiler sections), any renderer. */
public final class GpuParts implements ProfilerFiller {
	public static final boolean ACTIVE = Boolean.getBoolean("bench.gpu");
	static final String[] NAMES = {"other", "sky", "terrain", "entities", "translucent entities", "water", "clouds", "weather", "hand", "gui", "clear", "on top", "present", "swap", "textures", "screen effects", "submit features", "particles", "frame graph", "level", "lightmap"};
	private static final java.util.Map<String, Integer> LABELS = java.util.Map.ofEntries(
		java.util.Map.entry("sky", 1), java.util.Map.entry("solidTerrain", 2), java.util.Map.entry("renderSolidFeatures", 3),
		java.util.Map.entry("renderTranslucentFeatures", 4), java.util.Map.entry("translucentTerrain", 5), java.util.Map.entry("clouds", 6),
		java.util.Map.entry("weather", 7), java.util.Map.entry("hand", 8), java.util.Map.entry("gui", 9), java.util.Map.entry("clear", 10),
		java.util.Map.entry("always_on_top", 11), java.util.Map.entry("present", 12), java.util.Map.entry("swapBuffers", 13), java.util.Map.entry("textures", 14), java.util.Map.entry("screenEffects", 15), java.util.Map.entry("submitFeatures", 16), java.util.Map.entry("particles", 17), java.util.Map.entry("executeFrameGraph", 18), java.util.Map.entry("level", 19), java.util.Map.entry("lightTex", 20));
	public static final GpuParts INSTANCE = new GpuParts();
	private static final int RING = 6;
	private static final int MAX = 96;
	private final int[][] queries = new int[RING][MAX];
	private final int[][] labels = new int[RING][MAX];
	private final int[] count = new int[RING];
	private final boolean[] pending = new boolean[RING];
	private int frame;
	private boolean active;
	private final int[] stack = new int[128];
	private int depth;
	private double[] sums = new double[64];
	private final java.util.List<String> names = new java.util.ArrayList<>(java.util.List.of(NAMES));
	private final java.util.Map<String, Integer> dynamic = new java.util.HashMap<>();

	/** Frame-graph pass names get their own labels. */
	public void pushPass(String name) {
		Integer id = this.dynamic.get(name);
		if (id == null) {
			id = this.names.size();
			this.names.add("pass " + name);
			this.dynamic.put(name, id);
			if (id >= this.sums.length) this.sums = java.util.Arrays.copyOf(this.sums, id * 2);
		}
		int parent = this.current();
		if (this.depth < this.stack.length) this.stack[this.depth] = id;
		this.depth++;
		if (id != parent) this.mark(id);
	}
	private int frames;
	private boolean collecting;

	public void collect(boolean on) {
		this.collecting = on;
	}

	public String report() {
		StringBuilder b = new StringBuilder("[bench] GPU ms/frame over " + this.frames + " frames:");
		double total = 0;
		for (int i = 0; i < this.names.size(); i++) {
			total += this.sums[i];
		}
		b.append(String.format(Locale.ROOT, " total %.2f", total / Math.max(1, this.frames)));
		for (int i = 0; i < this.names.size(); i++) {
			b.append(String.format(Locale.ROOT, ", %s %.2f", this.names.get(i), this.sums[i] / Math.max(1, this.frames)));
		}
		return b.toString();
	}

	private int current() {
		return this.depth == 0 ? 0 : this.stack[Math.min(this.depth, this.stack.length) - 1];
	}

	private void mark(int label) {
		if (!this.active) {
			return;
		}
		int slot = this.frame % RING;
		GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
		int n = this.count[slot];
		if (n >= MAX) {
			this.active = false;
			return;
		}
		if (this.queries[slot][n] == 0) {
			this.queries[slot][n] = GL15.glGenQueries();
		}
		this.labels[slot][n] = label;
		GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, this.queries[slot][n]);
		this.count[slot] = n + 1;
	}

	@Override
	public void startTick() {
		this.depth = 0;
		for (int r = 0; r < RING; r++) {
			if (!this.pending[r] || r == this.frame % RING) {
				continue;
			}
			int last = this.queries[r][this.count[r] - 1];
			if (GL15.glGetQueryObjecti(last, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) {
				continue;
			}
			this.pending[r] = false;
			for (int i = 0; i < this.count[r]; i++) {
				long ns = GL33.glGetQueryObjecti64(this.queries[r][i], GL15.GL_QUERY_RESULT);
				if (this.collecting) {
					this.sums[this.labels[r][i]] += ns / 1.0E6;
				}
			}
			if (this.collecting) {
				this.frames++;
			}
		}
		int slot = this.frame % RING;
		this.pending[slot] = false;
		if (GL15.glGetQueryi(GL33.GL_TIME_ELAPSED, GL15.GL_CURRENT_QUERY) != 0) {
			this.active = false;
			return;
		}
		if (this.queries[slot][0] == 0) {
			this.queries[slot][0] = GL15.glGenQueries();
		}
		this.labels[slot][0] = 0;
		this.count[slot] = 1;
		GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, this.queries[slot][0]);
		this.active = true;
	}

	@Override
	public void endTick() {
		if (!this.active) {
			return;
		}
		GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
		this.active = false;
		this.pending[this.frame % RING] = true;
		this.frame++;
	}

	@Override
	public void push(String name) {
		int parent = this.current();
		Integer label = LABELS.get(name);
		int own = label == null ? parent : label;
		if (this.depth < this.stack.length) {
			this.stack[this.depth] = own;
		}
		this.depth++;
		if (own != parent) {
			this.mark(own);
		}
	}

	@Override
	public void push(Supplier<String> name) {
		this.push(name.get());
	}

	@Override
	public void pop() {
		if (this.depth == 0) {
			return;
		}
		int was = this.current();
		this.depth--;
		int now = this.current();
		if (now != was) {
			this.mark(now);
		}
	}

	@Override
	public void popPush(String name) {
		this.pop();
		this.push(name);
	}

	@Override
	public void popPush(Supplier<String> name) {
		this.pop();
		this.push(name.get());
	}

	@Override
	public void markForCharting(MetricCategory category) {
	}

	@Override
	public void incrementCounter(String name, int amount) {
	}

	@Override
	public void incrementCounter(Supplier<String> name, int amount) {
	}
}
