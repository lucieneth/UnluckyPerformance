package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.performance.render.terrain.TerrainDepth;

/** FastTerrain: reads the depth of the terrain before mobs and items are drawn. */
@Mixin(LevelRenderer.class)
abstract class TerrainDepthMixin {
	@Shadow
	@Final
	private LevelTargetBundle targets;
	/** The mobs of this frame wait until the depth is taken. */
	@Unique
	private boolean unlucky$waiting;

	// Not required: another mod may draw the level its own way, and then nothing is skipped.
	@WrapOperation(method = "lambda$addMainPass$0", require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;executeSolid(Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender$ImprovedFogTextures;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;Lcom/mojang/renderpearl/api/commands/RenderPass;Z)V"))
	private void unlucky$depth(LevelRenderer self, ChunkSectionsToRender terrain, ChunkSectionsToRender.ImprovedFogTextures fog,
			FeatureRenderDispatcher.PreparedFrame features, RenderPass pass, boolean hasWaterMask, Operation<Void> original,
			@Local LocalRef<RenderPass> local) {
		if (!TerrainDepth.due()) {
			original.call(self, terrain, fog, features, pass, hasWaterMask);
			return;
		}
		unlucky$waiting = true;
		try {
			original.call(self, terrain, fog, features, pass, hasWaterMask);
		} finally {
			unlucky$waiting = false;
		}
		RenderPass next = TerrainDepth.capture(pass, targets.main.get(), targets.waterMask.get().getColorTextureView());
		local.set(next);
		features.executeSolid(next);
	}

	@WrapOperation(method = "executeSolid", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeSolid(Lcom/mojang/renderpearl/api/commands/RenderPass;)V"))
	private void unlucky$mobsLater(FeatureRenderDispatcher.PreparedFrame features, RenderPass pass, Operation<Void> original) {
		if (!unlucky$waiting) original.call(features, pass);
	}
}
