package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.state.level.BlockBreakingRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.cache.RenderCache;
import unlucky.performance.render.cache.TerrainChests;

/** GeometryCache. */
@Mixin(LevelRenderer.class)
public class LevelRendererMixin {
	@Inject(method = "submitBlockEntities", at = @At("HEAD"))
	private void unlucky$beginModels(PoseStack poseStack, LevelRenderState renderState, SubmitNodeCollector collector,
			CallbackInfo ci) {
		RenderCache.nextFrame();
		RenderCache.blockEntities = renderState.blockEntityRenderStates.size();
	}

	/** Cracks on a chest that is part of the terrain need its real shape. */
	@WrapOperation(method = "submitBlockDestroyAnimation", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/block/BlockStateModelSet;get(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;"))
	private BlockStateModel unlucky$crackedChest(BlockStateModelSet models, BlockState block, Operation<BlockStateModel> original,
			@Local BlockBreakingRenderState breaking) {
		var level = Minecraft.getInstance().level;
		BlockStateModel chest = level == null ? null : TerrainChests.modelAt(level, breaking.blockPos(), block);
		return chest != null ? chest : original.call(models, block);
	}
}
