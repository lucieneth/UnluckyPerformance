package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import unlucky.performance.render.cache.SodiumSlice;
import unlucky.performance.render.cache.TerrainChests;

/**
 * The Sodium side of {@link SectionCompilerChestMixin}. Sodium asks for the model first and for the
 * block entity afterwards, so the decision is made once here and remembered for the second question.
 */
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask")
public abstract class SodiumMeshingTaskMixin {
	private static final String EXECUTE = "execute(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildContext;Lnet/caffeinemc/mods/sodium/client/util/task/CancellationToken;)Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;";

	@WrapOperation(method = EXECUTE, remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
			target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/pipeline/BlockRenderer;renderModel(Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)V"))
	private void unlucky$bakeChest(@Coerce Object renderer, BlockStateModel model, BlockState state, BlockPos pos,
			BlockPos offset, Operation<Void> original, @Share("chest") LocalRef<BlockEntity> chest) {
		if (TerrainChests.mayBake(state) && renderer instanceof SodiumSlice source && source.unlucky$slice() != null) {
			BlockEntity entity = source.unlucky$slice().getBlockEntity(pos);
			BlockStateModel baked = TerrainChests.modelFor(state, entity);
			if (baked != null) {
				chest.set(entity);
				model = baked;
			}
		}
		original.call(renderer, model, state, pos, offset);
	}

	@WrapOperation(method = EXECUTE, remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
			target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/data/BuiltSectionInfo$Builder;addBlockEntity(Lnet/minecraft/world/level/block/entity/BlockEntity;Z)V"))
	private void unlucky$skipChest(@Coerce Object builder, BlockEntity entity, boolean cull,
			Operation<Void> original, @Share("chest") LocalRef<BlockEntity> chest) {
		if (chest.get() != entity) original.call(builder, entity, cull);
	}
}
