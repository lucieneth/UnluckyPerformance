package unlucky.performance.render.cache;

import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.state.BlockState;

/** The other half of a chest, remembered on the chest for a moment. */
public interface ChestLookup extends LidLookup {
	DoubleBlockCombiner.NeighborCombineResult<?> unlucky$half(BlockState state, long period);

	void unlucky$half(BlockState state, long period, DoubleBlockCombiner.NeighborCombineResult<?> result);

	Lid unlucky$lid();

	@Override
	default boolean unlucky$moving() {
		return unlucky$lid().moving();
	}
}
