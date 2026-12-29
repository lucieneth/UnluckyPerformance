package unlucky.performance.mixin;

import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import net.caffeinemc.mods.sodium.client.util.iterator.ByteIterator;
import net.caffeinemc.mods.sodium.client.util.iterator.ReversibleByteArrayIterator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unlucky.performance.render.terrain.SectionCells;
import unlucky.performance.render.terrain.SkippingList;

/** FastTerrain: hidden sections stay out of the draw calls. */
@Mixin(value = ChunkRenderList.class, remap = false)
abstract class SodiumRenderListMixin implements SkippingList {
	@Shadow
	@Final
	private byte[] sectionsWithGeometry;
	@Shadow
	@Final
	private long[] sectionsWithGeometryMap;
	@Shadow
	private int sectionsWithGeometryCount;
	@Unique
	private byte[] unlucky$skipped;

	@Override
	public long[] unlucky$geometry() {
		return sectionsWithGeometryMap;
	}

	@Override
	public byte[] unlucky$skipped() {
		return unlucky$skipped;
	}

	@Override
	public void unlucky$skip(byte[] directions) {
		unlucky$skipped = directions;
	}

	@Inject(method = "sectionsWithGeometryIterator", at = @At("HEAD"), cancellable = true)
	private void unlucky$withoutHidden(boolean reverse, CallbackInfoReturnable<ByteIterator> cir) {
		byte[] skipped = unlucky$skipped;
		if (skipped == null) return;
		// Backwards is for see-through blocks only.
		int all = reverse ? 1 << SectionCells.SEE_THROUGH : (1 << SectionCells.DIRECTIONS) - 1;
		byte[] shown = new byte[sectionsWithGeometryCount];
		int count = 0;
		for (int i = 0; i < sectionsWithGeometryCount; i++) {
			int index = sectionsWithGeometry[i] & 255;
			if ((skipped[index] & all) != all) shown[count++] = (byte) index;
		}
		cir.setReturnValue(count == 0 ? null : new ReversibleByteArrayIterator(shown, count, reverse));
	}
}
