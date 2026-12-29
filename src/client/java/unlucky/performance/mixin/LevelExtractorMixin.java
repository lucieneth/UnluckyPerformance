package unlucky.performance.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.cache.FrameLookup;
import unlucky.performance.render.cache.TerrainChests;

@Mixin(LevelExtractor.class)
public class LevelExtractorMixin {
	/** GeometryCache: chests in the terrain are built again with everything else. */
	@Inject(method = "allChanged", at = @At("HEAD"))
	private void unlucky$rebuildChestModels(CallbackInfo ci) {
		TerrainChests.rebuild();
	}

	/** GeometryCache: what the item frames share is worked out once per pass over the entities. */
	@Inject(method = "extractVisibleEntities", at = @At("HEAD"))
	private void unlucky$beginItemFrames(Camera camera, Frustum frustum, DeltaTracker deltaTracker,
			LevelRenderState output, CallbackInfo ci) {
		FrameLookup.begin(frustum);
	}

	@Inject(method = "extractVisibleEntities", at = @At("RETURN"))
	private void unlucky$endItemFrames(Camera camera, Frustum frustum, DeltaTracker deltaTracker,
			LevelRenderState output, CallbackInfo ci) {
		FrameLookup.end();
	}
}
