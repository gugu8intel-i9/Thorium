package dev.thorium.render;

import dev.thorium.world.ThoriumSection;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Groups sections by the 8 by 4 by 8 region they are in, keeping the order they came in. */
final class Regions {
  private static final int XZ_SHIFT = 3;
  private static final int Y_SHIFT = 2;
  private static final int BITS = 21;
  private static final long MASK = (1L << BITS) - 1;

  private Regions() {}

  static Collection<List<ThoriumSection>> group(List<ThoriumSection> sections) {
    Long2ObjectMap<List<ThoriumSection>> regions = new Long2ObjectLinkedOpenHashMap<>();
    for (ThoriumSection section : sections) {
      regions.computeIfAbsent(key(section), key -> new ArrayList<>()).add(section);
    }
    return regions.values();
  }

  private static long key(ThoriumSection section) {
    return (section.chunkX >> XZ_SHIFT & MASK) << (2 * BITS)
        | (section.sectionY >> Y_SHIFT & MASK) << BITS
        | (section.chunkZ >> XZ_SHIFT & MASK);
  }
}
