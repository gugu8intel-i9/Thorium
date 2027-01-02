package dev.thorium.boot;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Works out the shapes of all states of all blocks, on every core instead of one. */
public final class BlockShapes {
  private static final List<BlockState> LEFT = new ArrayList<>();

  private BlockShapes() {}

  /**
   * Numbers all states and does the first of every block. That loads what the blocks need in the
   * usual order, which several threads at once could get stuck in.
   */
  public static void begin() {
    for (Block block : BuiltInRegistries.BLOCK) {
      List<BlockState> states = block.getStateDefinition().getPossibleStates();
      states.forEach(Block.BLOCK_STATE_REGISTRY::add);
      states.getFirst().initCache();
      LEFT.addAll(states.subList(1, states.size()));
    }
  }

  /** Does the rest. */
  public static void finish() {
    LEFT.parallelStream().forEach(BlockState::initCache);
    LEFT.clear();
  }
}
