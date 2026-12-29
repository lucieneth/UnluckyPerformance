package unlucky.performance.render.cache;

import net.minecraft.world.level.BlockGetter;

/** Sodium's block renderer with the world copy it is meshing. */
public interface SodiumSlice {
	BlockGetter unlucky$slice();
}
