package unlucky.performance.mixin;

import net.caffeinemc.mods.sodium.client.render.chunk.data.BuiltSectionInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import unlucky.performance.render.terrain.SectionCells;

/** FastTerrain: carries where the blocks of a section are to the render thread. */
@Mixin(value = BuiltSectionInfo.class, remap = false)
abstract class SodiumSectionInfoMixin implements SectionCells.Holder {
	@Unique
	private long[] unlucky$cells;

	@Override
	public long[] unlucky$cells() {
		return unlucky$cells;
	}

	@Override
	public void unlucky$cells(long[] cells) {
		unlucky$cells = cells;
	}
}
