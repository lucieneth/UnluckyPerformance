package unlucky.performance.mixin;

import net.caffeinemc.mods.sodium.client.render.chunk.data.BuiltSectionInfo;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.terrain.HiddenTerrain;
import unlucky.performance.render.terrain.SectionCells;

/** FastTerrain: when a wall opens, what was hidden behind it has to show at once. */
@Mixin(value = RenderRegion.class, remap = false)
abstract class SodiumRenderRegionMixin implements SectionCells.Region {
	@Shadow
	@Final
	private byte[] sectionFlags;
	@Unique
	private final long[][] unlucky$cells = new long[RenderRegion.REGION_SIZE][];

	@Override
	public long[][] unlucky$sectionCells() {
		return unlucky$cells;
	}

	@Inject(method = "setSectionRenderState", at = @At("HEAD"))
	private void unlucky$changed(int id, BuiltSectionInfo info, CallbackInfo ci) {
		unlucky$changed(id);
		unlucky$cells[id] = ((SectionCells.Holder) info).unlucky$cells();
	}

	@Inject(method = "clearSectionRenderState", at = @At("HEAD"))
	private void unlucky$gone(int id, CallbackInfo ci) {
		unlucky$changed(id);
		unlucky$cells[id] = null;
	}

	@Unique
	private void unlucky$changed(int id) {
		// The lowest bit: it has blocks. What was empty covered nothing.
		if ((sectionFlags[id] & 1) != 0) HiddenTerrain.changed((RenderRegion) (Object) this, id);
	}
}
