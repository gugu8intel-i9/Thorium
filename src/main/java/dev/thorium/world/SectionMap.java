package dev.thorium.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Collection;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import org.jspecify.annotations.Nullable;

/** Sections by place, each linked to the six next to it. */
final class SectionMap {
  private final Long2ObjectMap<ThoriumSection> sections = new Long2ObjectOpenHashMap<>();

  public Collection<ThoriumSection> all() {
    return this.sections.values();
  }

  @Nullable
  public ThoriumSection get(int x, int y, int z) {
    return this.sections.get(SectionPos.asLong(x, y, z));
  }

  @Nullable ThoriumSection get(long key) {
    return this.sections.get(key);
  }

  boolean holds(ThoriumSection section) {
    return section.equals(this.sections.get(section.key));
  }

  ThoriumSection add(int x, int y, int z) {
    ThoriumSection section = new ThoriumSection(x, y, z);
    this.sections.put(section.key, section);
    for (Direction direction : Direction.values()) {
      int d = direction.get3DDataValue();
      ThoriumSection neighbor =
          this.get(x + direction.getStepX(), y + direction.getStepY(), z + direction.getStepZ());
      section.neighbors[d] = neighbor;
      if (neighbor != null) {
        neighbor.neighbors[d ^ 1] = section;
      }
    }
    return section;
  }

  @Nullable ThoriumSection remove(int x, int y, int z) {
    ThoriumSection section = this.sections.remove(SectionPos.asLong(x, y, z));
    if (section != null) {
      for (int d = 0; d < section.neighbors.length; d++) {
        if (section.neighbors[d] != null) {
          section.neighbors[d].neighbors[d ^ 1] = null;
        }
      }
    }
    return section;
  }

  void clear() {
    this.sections.clear();
  }
}
