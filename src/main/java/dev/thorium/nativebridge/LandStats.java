package dev.thorium.nativebridge;

import java.util.EnumMap;
import java.util.Map;

/** What is there of the land, and what the last frame drew of it. */
public final class LandStats {
  static final int NUMBERS = 32;
  private final Map<Count, Long> values = new EnumMap<>(Count.class);

  /** The numbers, in the order the core gives them. */
  public enum Count {
    /** Sections in view. */
    VISIBLE,
    /** Those not built yet. */
    UNBUILT,
    /** Those with anything to draw. */
    DRAWABLE,
    DRAWS,
    /** Runs of faces before they were joined. */
    RUNS,
    /** Faces drawn, by kind: whole solid blocks first. */
    SOLID_BLOCKS,
    CUTOUT_BLOCKS,
    SOLID_MODELS,
    CUTOUT_MODELS,
    TRANSLUCENT,
    /** Groups of faces turned away or out of view. */
    GROUPS_SKIPPED,
    WATER_MISSING,
    /** Sections to build now, and those that wait for their neighbours. */
    READY,
    WAITING,
    USED_BYTES,
    BUDGET_BYTES,
    ONLY_IN_MEMORY,
    EVICTED,
    RESTORED,
    IN_FLIGHT,
    CACHE_BYTES,
    CACHE_HITS,
    CACHE_MISSES,
    BUILT,
    BUILT_EARLY,
    BUILD_NANOS,
    BUILT_FACES,
    FACES_BEFORE_JOINING,
    FACES_AFTER_JOINING,
    /** Faces drawn, all but the see-through ones. */
    OPAQUE_FACES
  }

  /** {@code numbers} come in the order of {@link Count}. */
  LandStats(long... numbers) {
    for (Count count : Count.values()) {
      this.values.put(count, numbers[this.values.size()]);
    }
  }

  /** One of the numbers. */
  public long get(Count count) {
    return this.values.get(count);
  }

  /** How many sections were built in this world. */
  public long built() {
    return this.get(Count.BUILT);
  }

  /** Builds that can happen now, without the ring of chunks still waiting for neighbours. */
  public long activeBuilds() {
    return this.get(Count.READY) + this.get(Count.IN_FLIGHT);
  }

  /** How many sections still wait to be built. */
  public long pendingBuilds() {
    return this.activeBuilds() + this.get(Count.WAITING);
  }
}
