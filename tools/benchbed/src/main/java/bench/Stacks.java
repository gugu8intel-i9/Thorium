package bench;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** With bench.stacks: looks at the main thread every millisecond and says what slow frames did more of than ordinary ones. */
final class Stacks {
	private record Sample(long at, StackTraceElement[] stack, Thread.State state) {}
	private record Frame(long start, long end) {}

	static final boolean ON = Boolean.getBoolean("bench.stacks");
	private static final List<Sample> samples = java.util.Collections.synchronizedList(new ArrayList<>());
	private static final List<Frame> frames = new ArrayList<>();
	private static volatile boolean running;

	static void frame(long start, long end) {
		if (!running) {
			running = true;
			Thread main = Thread.currentThread();
			Thread t = new Thread(() -> {
				while (running) {
					samples.add(new Sample(System.nanoTime(), main.getStackTrace(), main.getState()));
					java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);
				}
			}, "bench-stacks");
			t.setDaemon(true);
			t.setPriority(Thread.MAX_PRIORITY);
			t.start();
		}
		frames.add(new Frame(start, end));
	}

	static void report() {
		running = false;
		List<Frame> sorted = new ArrayList<>(frames);
		sorted.sort(Comparator.comparingLong(f -> f.start - f.end));
		int n = sorted.size(), slowCount = Math.max(5, n / 50);
		List<Frame> slow = sorted.subList(0, slowCount), middle = sorted.subList(n / 4, n * 3 / 4);
		TreeMap<Long, List<Sample>> byTime = new TreeMap<>();
		frames.forEach(f -> byTime.put(f.start, new ArrayList<>()));
		for (Sample s : samples) { var e = byTime.floorEntry(s.at); if (e != null) e.getValue().add(s); }
		Map<String, Double> a = share(slow, byTime), b = share(middle, byTime);
		System.out.printf("[stacks] slowest %d of %d frames: %.1f ms each; middle ones %.1f ms%n", slowCount, n, ms(slow), ms(middle));
		a.entrySet().stream().sorted(Comparator.comparingDouble(e -> b.getOrDefault(e.getKey(), 0.0) - e.getValue())).limit(Integer.getInteger("bench.stackLines", 70))
			.forEach(e -> System.out.printf("[stacks] +%.2f ms (slow %.2f, middle %.2f) %s%n", e.getValue() - b.getOrDefault(e.getKey(), 0.0), e.getValue(), b.getOrDefault(e.getKey(), 0.0), e.getKey()));
		for (Frame f : slow.subList(0, Math.min(12, slowCount))) {
			Map<String, Integer> top = new HashMap<>();
			for (Sample s : byTime.get(f.start)) top.merge(line(s), 1, Integer::sum);
			StringBuilder out = new StringBuilder();
			top.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(4).forEach(e -> out.append("  ").append(e.getValue()).append("x ").append(e.getKey()));
			System.out.printf("[stacks] frame at %.1f s, %.1f ms, %d looks:%s%n", (f.start - frames.get(0).start) / 1e9, (f.end - f.start) / 1e6, byTime.get(f.start).size(), out);
		}
	}

	/** The innermost method of Minecraft's, Thorium's or the driver's, with who called it. */
	private static String line(Sample s) {
		StringBuilder b = new StringBuilder();
		int shown = 0;
		for (StackTraceElement e : s.stack) {
			if (shown > 0 && e.getClassName().startsWith("java.")) continue;
			if (shown++ > 0) b.append(" < ");
			b.append(name(e));
			if (shown == 4) break;
		}
		return b.toString();
	}

	private static String name(StackTraceElement e) { return e.getClassName().substring(e.getClassName().lastIndexOf('.') + 1) + "." + e.getMethodName(); }

	private static double ms(List<Frame> f) { return f.stream().mapToLong(x -> x.end - x.start).average().orElse(0) / 1e6; }

	/** Milliseconds a frame spent in each method, callees included. */
	private static Map<String, Double> share(List<Frame> some, TreeMap<Long, List<Sample>> byTime) {
		Map<String, Double> sum = new HashMap<>();
		for (Frame f : some) {
			List<Sample> in = byTime.get(f.start);
			if (in.isEmpty()) { sum.merge("(never looked: everything was stopped)", (f.end - f.start) / 1e6, Double::sum); continue; }
			long last = f.start;
			for (Sample s : in) {
				double took = (s.at - last) / 1e6;
				last = s.at;
				if (took > 6) sum.merge("(gap of over 6 ms between looks)", took, Double::sum);
				var seen = new HashSet<String>();
				for (StackTraceElement e : s.stack) if (seen.add(name(e))) sum.merge(name(e), took, Double::sum);
			}
		}
		sum.replaceAll((k, v) -> v / some.size());
		return sum;
	}
}
