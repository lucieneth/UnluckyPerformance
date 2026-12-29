package unlucky.performance.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

import unlucky.performance.render.cache.ChestLookup;

/** GeometryCache: a chest remembers its other half for a moment, and whether its lid moves. */
@Mixin(ChestBlockEntity.class)
public abstract class ChestBlockEntityMixin implements ChestLookup {
	@Unique
	private BlockState unlucky$state;
	@Unique
	private long unlucky$period;
	@Unique
	private DoubleBlockCombiner.NeighborCombineResult<?> unlucky$result;

	@Override
	public DoubleBlockCombiner.NeighborCombineResult<?> unlucky$half(BlockState state, long period) {
		return unlucky$state == state && unlucky$period == period ? unlucky$result : null;
	}

	@Override
	public void unlucky$half(BlockState state, long period, DoubleBlockCombiner.NeighborCombineResult<?> result) {
		unlucky$state = state;
		unlucky$period = period;
		unlucky$result = result;
	}

	@Unique
	private final Lid unlucky$lid = new Lid();

	@Override
	public Lid unlucky$lid() {
		return unlucky$lid;
	}

	@Inject(method = "triggerEvent", at = @At("HEAD"))
	private void unlucky$lidEvent(int id, int players, CallbackInfoReturnable<Boolean> cir) {
		ChestBlockEntity self = (ChestBlockEntity) (Object) this;
		if (id == 1 && self.getLevel() != null && self.getLevel().isClientSide()) {
			unlucky$lid.event(self.getBlockPos(), players > 0);
		}
	}

	@Inject(method = "lidAnimateTick", at = @At("TAIL"))
	private static void unlucky$lidTick(Level level, BlockPos pos, BlockState state, ChestBlockEntity entity,
			CallbackInfo ci) {
		Lid lid = ((ChestLookup) entity).unlucky$lid();
		if (!lid.moving()) return;
		lid.tick(pos, entity.getOpenNess(0) == 0 && entity.getOpenNess(1) == 0);
		if (lid.movingItself() && state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			lid.movePartner(entity, level.getBlockEntity(ChestBlock.getConnectedBlockPos(pos, state)));
		}
	}
}
