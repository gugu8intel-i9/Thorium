package dev.thorium.nativebridge;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;
import net.minecraft.core.SectionPos;
import org.joml.Matrix4fc;

/**
 * The land as the Rust core keeps it: every section's mesh, what of it shows, and the drawing. Only
 * for the thread that draws.
 */
public final class Land {
  /** The most rows each list of a frame can have. */
  private static final int MOST = 4096;

  private static final int MATRIX_FLOATS = 16;
  private static final int NOTE_BYTES = 4096;
  private static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT;
  private static final ValueLayout.OfLong LONG = ValueLayout.JAVA_LONG;
  private static final ValueLayout ADDR = ValueLayout.ADDRESS;
  private static final MethodHandle CREATE =
      NativeLibrary.link("thorium_land_create", FunctionDescriptor.of(INT, INT, LONG, INT));
  private static final MethodHandle OPEN =
      NativeLibrary.link("thorium_land_open", FunctionDescriptor.ofVoid(INT, INT, INT, LONG, INT));
  private static final MethodHandle CLOSE =
      NativeLibrary.link("thorium_land_close", FunctionDescriptor.ofVoid());
  private static final MethodHandle CHUNK =
      NativeLibrary.link("thorium_land_chunk", FunctionDescriptor.ofVoid(INT, INT, INT, LONG));
  private static final MethodHandle CHANGED =
      NativeLibrary.link("thorium_land_changed", FunctionDescriptor.ofVoid(INT, INT, INT, INT));
  private static final MethodHandle IS_BUILT =
      NativeLibrary.link("thorium_land_is_built", FunctionDescriptor.of(INT, INT, INT, INT));
  private static final MethodHandle UPDATE =
      NativeLibrary.link(
          "thorium_land_update", FunctionDescriptor.ofVoid(ADDR, ADDR, ADDR, ADDR, INT, ADDR));
  private static final MethodHandle IS_AIR =
      NativeLibrary.link("thorium_land_is_air", FunctionDescriptor.ofVoid(INT));
  private static final MethodHandle SEND_BUILDER =
      NativeLibrary.link("thorium_land_send_builder", FunctionDescriptor.of(INT, INT, INT));
  private static final MethodHandle LOOK =
      NativeLibrary.link("thorium_land_look", FunctionDescriptor.ofVoid(ADDR, ADDR, INT, ADDR));
  private static final MethodHandle DRAW =
      NativeLibrary.link("thorium_land_draw", FunctionDescriptor.of(INT, ADDR, ADDR));
  private static final MethodHandle STATS =
      NativeLibrary.link("thorium_land_stats", FunctionDescriptor.ofVoid(ADDR));
  private static final MethodHandle NOTES =
      NativeLibrary.link("thorium_land_notes", FunctionDescriptor.of(INT, ADDR, INT));

  private final MemorySegment numbers = memory(ValueLayout.JAVA_DOUBLE, LandFrame.NUMBERS);
  private final MemorySegment matrix = memory(ValueLayout.JAVA_FLOAT, MATRIX_FLOATS);
  private final MemorySegment first = memory(INT, MOST * Candidate.INTS);
  private final MemorySegment second = memory(INT, MOST * Candidate.INTS);
  private final MemorySegment counts = memory(INT, 3);
  private final MemorySegment stats = memory(LONG, LandStats.NUMBERS);
  private final MemorySegment notes = memory(ValueLayout.JAVA_BYTE, NOTE_BYTES);

  /** What can happen to a chunk, by the numbers the core uses. */
  public enum ChunkEvent {
    CAME_UNLIT(0),
    CAME_LIT(1),
    LIT(2),
    GONE(3);

    private final int code;

    ChunkEvent(int code) {
      this.code = code;
    }
  }

  /** A mesh that came back: the builder's job, the section it was for, and if it is drawn now. */
  public record Taken(int job, int section, boolean used) {
    private static final int INTS = 3;
  }

  /** A section to build. */
  public record Candidate(int section, SectionPos pos, boolean edited) {
    private static final int INTS = 5;
  }

  /** What a frame starts with, and how many builders may be sent. */
  public record Work(List<Taken> taken, List<Candidate> candidates, int builders) {
    /** Keeps its own lists. */
    public Work {
      taken = List.copyOf(taken);
      candidates = List.copyOf(candidates);
    }
  }

  /** How a world is opened. */
  public record Opening(int lowest, int highest, int builders, long cacheBytes, int tileSize) {}

  /** {@code plainVertices} is for old cards. */
  public Land(boolean plainVertices, long budget, int distance) {
    int result =
        NativeLibrary.call(() -> (int) CREATE.invokeExact(plainVertices ? 1 : 0, budget, distance));
    if (result != 0) {
      throw new IllegalStateException("the graphics card refused to draw the land");
    }
  }

  /** Memory for numbers the core reads or writes, kept for good. */
  public static MemorySegment memory(ValueLayout type, int count) {
    return Arena.global().allocate(type, count);
  }

  /** Starts from nothing, for a new world or settings. */
  public void open(Opening how) {
    NativeLibrary.run(() -> {
      OPEN.invokeExact(how.lowest, how.highest, how.builders, how.cacheBytes, how.tileSize);
    });
  }

  /** Forgets the world. */
  public void close() {
    NativeLibrary.run(() -> {
      CLOSE.invokeExact();
    });
  }

  /** Something happened to a chunk. */
  public void chunk(int x, int z, ChunkEvent event, long now) {
    NativeLibrary.run(() -> {
      CHUNK.invokeExact(x, z, event.code, now);
    });
  }

  /** Something in a section changed; {@code edited} if the player did it. */
  public void changed(SectionPos at, boolean edited) {
    NativeLibrary.run(() -> {
      CHANGED.invokeExact(at.x(), at.y(), at.z(), edited ? 1 : 0);
    });
  }

  /** Whether a section has been built yet. */
  public boolean isBuilt(SectionPos at) {
    return NativeLibrary.call(() -> (int) IS_BUILT.invokeExact(at.x(), at.y(), at.z())) != 0;
  }

  /** Takes in what changed and was built. */
  public Work update(LandFrame frame, Matrix4fc viewProjection) {
    MemorySegment.copy(
        frame.numbers(), 0, this.numbers, ValueLayout.JAVA_DOUBLE, 0L, LandFrame.NUMBERS);
    this.copyMatrix(viewProjection);
    NativeLibrary.run(() -> {
      UPDATE.invokeExact(this.numbers, this.matrix, this.first, this.second, MOST, this.counts);
    });
    return new Work(
        this.rows(this.first, 0, Taken.INTS, row -> new Taken(row[0], row[1], row[2] != 0)),
        this.rows(
            this.second,
            1,
            Candidate.INTS,
            row -> new Candidate(row[0], SectionPos.of(row[1], row[2], row[3]), row[4] != 0)),
        this.counts.getAtIndex(INT, 2));
  }

  private <T> List<T> rows(MemorySegment list, int count, int ints, Function<int[], T> read) {
    return IntStream.range(0, this.counts.getAtIndex(INT, count))
        .mapToObj(row -> read.apply(ints(list, row, ints)))
        .toList();
  }

  private void copyMatrix(Matrix4fc from) {
    float[] floats = from.get(new float[MATRIX_FLOATS]);
    MemorySegment.copy(floats, 0, this.matrix, ValueLayout.JAVA_FLOAT, 0L, MATRIX_FLOATS);
  }

  private static int[] ints(MemorySegment list, int row, int ints) {
    return list.asSlice((long) row * ints * Integer.BYTES, (long) ints * Integer.BYTES)
        .toArray(INT);
  }

  /** A section holds nothing but air. */
  public void isAir(int section) {
    NativeLibrary.run(() -> {
      IS_AIR.invokeExact(section);
    });
  }

  /** A builder is sent off with a copy of a section's blocks; returns the number of its job. */
  public int sendBuilder(int section, boolean hasBlockEntities) {
    return NativeLibrary.call(
        () -> (int) SEND_BUILDER.invokeExact(section, hasBlockEntities ? 1 : 0));
  }

  /**
   * Finds out what shows this frame: gives the numbers of the animated textures in view, and of the
   * sections in view with chests and the like.
   */
  public void look(IntConsumer sprites, IntConsumer sections) {
    NativeLibrary.run(() -> {
      LOOK.invokeExact(this.first, this.second, MOST, this.counts);
    });
    Arrays.stream(ints(this.first, 0, this.counts.getAtIndex(INT, 0))).forEach(sprites);
    Arrays.stream(ints(this.second, 0, this.counts.getAtIndex(INT, 1))).forEach(sections);
  }

  /** Draws one pass; returns false if the graphics card refused. */
  public static boolean draw(MemorySegment ints, MemorySegment floats) {
    return NativeLibrary.call(() -> (int) DRAW.invokeExact(ints, floats)) >= 0;
  }

  /** What is there, and what the last frame drew. */
  public LandStats stats() {
    NativeLibrary.run(() -> {
      STATS.invokeExact(this.stats);
    });
    return new LandStats(this.stats.toArray(LONG));
  }

  /** What the log should say, a line each; mostly empty. */
  public String notes() {
    int length = NativeLibrary.call(() -> (int) NOTES.invokeExact(this.notes, NOTE_BYTES));
    return length == 0
        ? ""
        : new String(
            this.notes.asSlice(0L, length).toArray(ValueLayout.JAVA_BYTE), StandardCharsets.UTF_8);
  }
}
