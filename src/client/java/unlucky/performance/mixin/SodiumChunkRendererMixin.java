package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.data.SectionRenderDataStorage;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.performance.render.terrain.SkippingList;

/** FastTerrain: of a section that is partly hidden, the directions with nothing to see stay out too. */
@Mixin(value = DefaultChunkRenderer.class, remap = false)
abstract class SodiumChunkRendererMixin {
	@WrapOperation(method = "fillCommandBuffer", at = @At(value = "INVOKE",
			target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/data/SectionRenderDataStorage;getDataPointer(I)J"))
	private static long unlucky$whichSection(SectionRenderDataStorage storage, int index, Operation<Long> original,
			@Share("section") LocalIntRef section) {
		section.set(index);
		return original.call(storage, index);
	}

	@WrapOperation(method = "fillCommandBuffer", at = @At(value = "INVOKE",
			target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/data/SectionRenderDataUnsafe;getSliceMask(J)I"))
	private static int unlucky$onlyWhatShows(long data, Operation<Integer> original, @Local(argsOnly = true) ChunkRenderList list,
			@Local(argsOnly = true) TerrainRenderPass pass, @Share("section") LocalIntRef section) {
		int directions = original.call(data);
		byte[] skipped = ((SkippingList) list).unlucky$skipped();
		return skipped == null || pass.isTranslucent() ? directions : directions & ~skipped[section.get()];
	}
}
