package dev.thorium.world;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class SectionMapTest {
  private static final int UP = Direction.UP.get3DDataValue();
  private static final int DOWN = Direction.DOWN.get3DDataValue();
  private final SectionMap map = new SectionMap();

  @Test
  void linksNeighbours() {
    ThoriumSection below = this.map.add(-5, 2, 7);
    ThoriumSection above = this.map.add(-5, 3, 7);
    assertSame(above, below.neighbors[UP]);
    assertSame(below, above.neighbors[DOWN]);
  }

  @Test
  void unlinksRemovedSections() {
    ThoriumSection below = this.map.add(0, 2, 0);
    ThoriumSection above = this.map.add(0, 3, 0);
    assertSame(above, this.map.remove(0, 3, 0));
    assertNull(below.neighbors[UP]);
    assertNull(this.map.get(0, 3, 0));
    assertFalse(this.map.holds(above));
  }

  @Test
  void holdsOnlyTheSectionInUse() {
    ThoriumSection old = this.map.add(1, 1, 1);
    ThoriumSection current = this.map.add(1, 1, 1);
    assertFalse(this.map.holds(old));
    assertTrue(this.map.holds(current));
  }
}
