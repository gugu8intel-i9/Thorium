package dev.thorium.render;

import java.nio.IntBuffer;
import java.util.Arrays;
import org.lwjgl.system.MemoryUtil;

/**
 * The list of draws for one frame: for each kind of face, which stretches of its buffer to draw.
 * Stretches close together are joined, as that many fewer draws are worth a few hidden quads. Each
 * command is five ints, in the order the graphics card reads them itself on the better tiers.
 */
final class DrawCommands {
  static final int COMMAND_INTS = 5;
  private static final int INDICES_PER_QUAD = 6;
  private static final long CORNERS = 4L;
  private static final long MOST_QUADS = 65536L;
  private static final int FIRST_COMMANDS = 65536;
  private static final int FIRST_RANGES = 1024;
  private static final int FIRST_SEGMENTS = 256;
  private static final long LOW = 0xFFFFFFFFL;
  private IntBuffer commands = MemoryUtil.memAllocInt(FIRST_COMMANDS * COMMAND_INTS);
  private final int[] start = new int[Kind.COUNT];
  private final int[] count = new int[Kind.COUNT];
  private final int[] firstSegment = new int[Kind.COUNT];
  private final int[] segments = new int[Kind.COUNT];

  /**
   * Draws are handed over in segments, one for each region; this is the command each ends before.
   */
  private int[] segmentEnds = new int[FIRST_SEGMENTS];

  private int segmentCount;
  private long[] ranges = new long[FIRST_RANGES];
  private int rangeCount;
  private int totalRanges;
  private int kind;
  private int gap;

  /**
   * Starts a frame. Ranges at most {@code joinGap} quads apart are joined, or none if it's below 0.
   */
  void clear(int joinGap) {
    this.gap = joinGap;
    this.commands.clear();
    Arrays.fill(this.count, 0);
    Arrays.fill(this.segments, 0);
    this.segmentCount = 0;
    this.totalRanges = 0;
  }

  void begin(int newKind) {
    this.kind = newKind;
    this.start[newKind] = this.size();
    this.rangeCount = 0;
    this.firstSegment[newKind] = this.segmentCount;
  }

  /** Draws the quads from {@code from} up to {@code to}. */
  void add(long from, long to) {
    this.totalRanges++;
    if (this.rangeCount == this.ranges.length) {
      this.ranges = Arrays.copyOf(this.ranges, this.ranges.length * 2);
    }
    this.ranges[this.rangeCount] = from << Integer.SIZE | to;
    this.rangeCount++;
  }

  /** Draws a run of the index buffer, at once and in the order added. */
  void addSorted(int indices, long firstIndex, long firstQuad) {
    this.totalRanges++;
    this.put(indices, (int) firstIndex, (int) (firstQuad * CORNERS));
  }

  void endSegment() {
    this.flush();
    int previous =
        this.segments[this.kind] == 0
            ? this.start[this.kind]
            : this.segmentEnds[this.segmentCount - 1];
    if (this.size() == previous) {
      return;
    }
    if (this.segmentCount == this.segmentEnds.length) {
      this.segmentEnds = Arrays.copyOf(this.segmentEnds, this.segmentCount * 2);
    }
    this.segmentEnds[this.segmentCount] = this.size();
    this.segmentCount++;
    this.segments[this.kind]++;
  }

  void end() {
    this.count[this.kind] = this.size() - this.start[this.kind];
  }

  private void flush() {
    int left = this.rangeCount;
    if (this.gap >= 0) {
      left = join(this.ranges, left, Kind.isGrid(this.kind) ? this.gap : this.gap / 2);
    }
    for (int i = 0; i < left; i++) {
      long end = this.ranges[i] & LOW;
      for (long from = this.ranges[i] >>> Integer.SIZE; from < end; from += MOST_QUADS) {
        int quads = (int) Math.min(MOST_QUADS, end - from);
        this.put(quads * INDICES_PER_QUAD, 0, (int) (from * CORNERS));
      }
    }
    this.rangeCount = 0;
  }

  private static int join(long[] ranges, int count, long gap) {
    Arrays.sort(ranges, 0, count);
    int joined = 0;
    for (int i = 0; i < count; i++) {
      long from = ranges[i] >>> Integer.SIZE;
      long to = ranges[i] & LOW;
      if (joined > 0 && from <= (ranges[joined - 1] & LOW) + gap) {
        long last = ranges[joined - 1];
        ranges[joined - 1] = (last & ~LOW) | Math.max(last & LOW, to);
      } else {
        ranges[joined] = ranges[i];
        joined++;
      }
    }
    return joined;
  }

  private void put(int indices, int firstIndex, int baseVertex) {
    if (this.commands.remaining() < COMMAND_INTS) {
      IntBuffer bigger = MemoryUtil.memAllocInt(this.commands.capacity() * 2);
      bigger.put(this.commands.flip());
      MemoryUtil.memFree(this.commands);
      this.commands = bigger;
    }
    this.commands.put(indices).put(1).put(firstIndex).put(baseVertex).put(0);
  }

  int size() {
    return this.commands.position() / COMMAND_INTS;
  }

  int ints() {
    return this.commands.position();
  }

  long address() {
    return MemoryUtil.memAddress0(this.commands);
  }

  /** All commands of this frame, to compare with the next. */
  int[] copy() {
    int[] copy = new int[this.ints()];
    this.commands.get(0, copy);
    return copy;
  }

  boolean same(int[] before) {
    return before.length == this.ints()
        && this.commands.slice(0, before.length).equals(IntBuffer.wrap(before));
  }

  /** Where a kind's commands begin, and how many there are. */
  int start(int of) {
    return this.start[of];
  }

  int count(int of) {
    return this.count[of];
  }

  int firstSegment(int of) {
    return this.firstSegment[of];
  }

  int segments(int of) {
    return this.segments[of];
  }

  int[] segmentEnds() {
    return this.segmentEnds;
  }

  int segmentCount() {
    return this.segmentCount;
  }

  int totalRanges() {
    return this.totalRanges;
  }

  long[] quads() {
    long[] quads = new long[Kind.COUNT];
    for (int k = 0; k < Kind.COUNT; k++) {
      for (int i = this.start[k]; i < this.start[k] + this.count[k]; i++) {
        quads[k] += this.commands.get(i * COMMAND_INTS) / INDICES_PER_QUAD;
      }
    }
    return quads;
  }
}
