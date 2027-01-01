package dev.thorium.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;

class VariantSearchTest {
  private static TerrainVariant search(boolean inPairs, ToDoubleFunction<TerrainVariant> cost) {
    VariantSearch search = new VariantSearch(TerrainVariant.DEFAULT, inPairs);
    TerrainVariant current = search.current();
    while (current != null) {
      search.report(cost.applyAsDouble(current));
      current = search.current();
    }
    return search.best();
  }

  @Test
  void findsTheFastestOfEachSetting() {
    TerrainVariant best =
        search(
            true,
            variant ->
                10.0
                    - (variant.regions() ? 2.0 : 0.0)
                    - (variant.sampling() == TerrainVariant.SIMPLE_MIP ? 3.0 : 0.0));
    assertTrue(best.regions());
    assertEquals(TerrainVariant.SIMPLE_MIP, best.sampling());
  }

  @Test
  void triesEverySettingOnNewerCards() {
    TerrainVariant best = search(false, variant -> 10.0 - (variant.dummyAttribute() ? 1.0 : 0.0));
    assertTrue(best.dummyAttribute());
  }

  @Test
  void staysWithWhatItHasForTinyGains() {
    TerrainVariant best = search(true, variant -> variant.regions() ? 9.9 : 10.0);
    assertFalse(best.regions());
  }

  @Test
  void isNotFooledByTheGameWarmingUp() {
    double[] ms = {20.0};
    TerrainVariant best =
        search(
            true,
            variant -> {
              ms[0] *= 0.99;
              return ms[0];
            });
    assertEquals(TerrainVariant.DEFAULT, best);
  }
}
