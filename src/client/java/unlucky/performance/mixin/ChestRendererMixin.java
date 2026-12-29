package unlucky.performance.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import unlucky.performance.render.cache.ChestLookup;
import unlucky.performance.render.cache.RenderCache;

/** GeometryCache: the other half of a chest is looked up 20 times a second, not every frame. */
@Mixin(ChestRenderer.class)
public abstract class ChestRendererMixin {
	// Only the search is kept. The lid and the light are still read from both halves every frame.
	@SuppressWarnings("unchecked")
	@WrapOperation(method = "extractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/client/renderer/blockentity/state/ChestRenderState;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V",
			at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/ChestBlock;combine(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Z)Lnet/minecraft/world/level/block/DoubleBlockCombiner$NeighborCombineResult;"))
	private DoubleBlockCombiner.NeighborCombineResult<? extends ChestBlockEntity> unlucky$rememberHalf(ChestBlock block, BlockState state,
			Level level, BlockPos pos, boolean ignoreBlocked,
			Operation<DoubleBlockCombiner.NeighborCombineResult<? extends ChestBlockEntity>> original,
			@Local(argsOnly = true) BlockEntity blockEntity) {
		long period = RenderCache.chestPeriod(pos);
		if (period < 0 || !(blockEntity instanceof ChestLookup chest)) return original.call(block, state, level, pos, ignoreBlocked);
		var known = chest.unlucky$half(state, period);
		if (known != null) {
			RenderCache.chestHits++;
			return (DoubleBlockCombiner.NeighborCombineResult<? extends ChestBlockEntity>) known;
		}
		var found = original.call(block, state, level, pos, ignoreBlocked);
		chest.unlucky$half(state, period, found);
		return found;
	}
}
