package bench;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Prices each kind of draw: a few frames without it, a few with everything, over and over in one run. */
public final class Cost {
	public static final boolean ACTIVE = Boolean.getBoolean("bench.cost");
	private static final String ONLY = System.getProperty("bench.costOnly", ".*");
	private static final int FRAMES = 6, SETTLE = 2;
	private static final List<String> NAMES = new ArrayList<>();
	private static final List<List<Double>> GAINS = new ArrayList<>();
	private static final List<Double> BASE = new ArrayList<>();
	private static int current, frame;
	private static boolean skipping, warm;
	private static double sum, before;
	private static long last, start;

	public static boolean skip(String name) {
		if (!ACTIVE || !warm) return false;
		int id = NAMES.indexOf(name);
		if (id < 0) {
			if (name.matches(ONLY)) { NAMES.add(name); GAINS.add(new ArrayList<>()); }
			return false;
		}
		return skipping && id == current;
	}

	public static void frame() {
		long now = System.nanoTime();
		if (start == 0) start = now;
		double ms = (now - last) / 1e6;
		last = now;
		if (now - start < 50_000_000_000L) return;
		warm = true;
		if (NAMES.isEmpty()) return;
		if (++frame > SETTLE) sum += ms;
		if (frame < FRAMES + SETTLE) return;
		double mean = sum / FRAMES;
		sum = 0; frame = 0;
		if (!skipping) { before = mean; BASE.add(mean); skipping = true; return; }
		GAINS.get(current).add(before - mean);
		skipping = false;
		if (++current >= NAMES.size()) { current = 0; print(); }
	}

	private static double median(List<Double> v) {
		double[] a = v.stream().mapToDouble(d -> d).sorted().toArray();
		return a.length == 0 ? 0 : (a[a.length / 2] + a[(a.length - 1) / 2]) / 2;
	}

	/** Mean and its standard error, without the wildest tenth at either end. */
	private static double[] stat(List<Double> v) {
		double[] a = v.stream().mapToDouble(d -> d).sorted().toArray();
		int cut = a.length / 10, n = a.length - 2 * cut;
		double m = 0, q = 0;
		for (int i = cut; i < cut + n; i++) m += a[i] / n;
		for (int i = cut; i < cut + n; i++) q += (a[i] - m) * (a[i] - m);
		return new double[] {m, n > 1 ? Math.sqrt(q / (n - 1) / n) : 0};
	}

	private static void print() {
		StringBuilder b = new StringBuilder(String.format("[cost] rounds %d base %.1f ms", GAINS.get(0).size(), median(BASE)));
		Integer[] order = new Integer[NAMES.size()];
		Arrays.setAll(order, i -> i);
		Arrays.sort(order, (x, y) -> Double.compare(median(GAINS.get(y)), median(GAINS.get(x))));
		for (int i : order) b.append(String.format("%n[cost] %6.1f  %s (mean %.2f +- %.2f)", median(GAINS.get(i)), NAMES.get(i), stat(GAINS.get(i))[0], stat(GAINS.get(i))[1]));
		System.out.println(b);
	}
}
