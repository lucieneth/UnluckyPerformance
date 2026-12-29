package unlucky.performance.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import unlucky.performance.render.cache.LidLookup;

/** GeometryCache: an ender chest knows whether its lid moves. */
@Mixin(EnderChestBlockEntity.class)
public abstract class EnderChestBlockEntityMixin implements LidLookup {
	@Unique
	private final Lid unlucky$lid = new Lid();

	@Override
	public boolean unlucky$moving() {
		return unlucky$lid.moving();
	}

	@Inject(method = "triggerEvent", at = @At("HEAD"))
	private void unlucky$lidEvent(int id, int players, CallbackInfoReturnable<Boolean> cir) {
		EnderChestBlockEntity self = (EnderChestBlockEntity) (Object) this;
		if (id == 1 && self.getLevel() != null && self.getLevel().isClientSide()) {
			unlucky$lid.event(self.getBlockPos(), players > 0);
		}
	}

	@Inject(method = "lidAnimateTick", at = @At("TAIL"))
	private static void unlucky$lidTick(Level level, BlockPos pos, BlockState state, EnderChestBlockEntity entity,
			CallbackInfo ci) {
		EnderChestBlockEntityMixin self = (EnderChestBlockEntityMixin) (Object) entity;
		if (self.unlucky$lid.moving()) {
			self.unlucky$lid.tick(pos, entity.getOpenNess(0) == 0 && entity.getOpenNess(1) == 0);
		}
	}
}
