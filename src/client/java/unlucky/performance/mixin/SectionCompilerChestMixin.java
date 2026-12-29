package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import unlucky.performance.render.cache.TerrainChests;

/**
 * GeometryCache: a closed chest becomes part of the section mesh. The section's list of block
 * entities belongs to the same mesh, so leaving the chest out of it switches both at once.
 */
@Mixin(SectionCompiler.class)
public abstract class SectionCompilerChestMixin {
	@WrapOperation(method = "compile", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/chunk/SectionCompiler;handleBlockEntity(Lnet/minecraft/client/renderer/chunk/SectionCompiler$Results;Lnet/minecraft/world/level/block/entity/BlockEntity;)V"))
	private void unlucky$bakeChest(SectionCompiler self, SectionCompiler.Results results, BlockEntity entity,
			Operation<Void> original, @Local BlockState state, @Share("chest") LocalRef<BlockStateModel> chest,
			@Share("chestState") LocalRef<BlockState> chestState) {
		BlockStateModel model = TerrainChests.modelFor(state, entity);
		chest.set(model);
		chestState.set(state);
		if (model == null) original.call(self, results, entity);
	}

	@WrapOperation(method = "compile", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/block/BlockStateModelSet;get(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;"))
	private BlockStateModel unlucky$chestModel(BlockStateModelSet models, BlockState state,
			Operation<BlockStateModel> original, @Share("chest") LocalRef<BlockStateModel> chest,
			@Share("chestState") LocalRef<BlockState> chestState) {
		BlockStateModel model = chest.get();
		if (model != null) {
			chest.set(null);
			if (chestState.get() == state) return model;
		}
		return original.call(models, state);
	}
}
