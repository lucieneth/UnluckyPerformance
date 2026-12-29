package unlucky.performance.mixin;

import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.terrain.HiddenTerrain;

/** FastTerrain: settles what is hidden before the draw calls are put together. */
@Mixin(value = RenderSectionManager.class, remap = false)
abstract class SodiumSectionManagerMixin {
	@Shadow
	public abstract SortedRenderLists getRenderLists();

	@Inject(method = "prepareChunkRendering", at = @At("HEAD"))
	private void unlucky$hidden(ChunkRenderMatrices matrices, double x, double y, double z, boolean indexed, CallbackInfo ci) {
		HiddenTerrain.beforeDrawing(matrices, x, y, z, getRenderLists().iterator(false));
	}
}
