package unlucky.performance.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import unlucky.performance.render.cache.LidLookup;

/** GeometryCache: a shulker box knows whether its lid moves. */
@Mixin(ShulkerBoxBlockEntity.class)
public abstract class ShulkerBoxBlockEntityMixin implements LidLookup {
	@Unique
	private final Lid unlucky$lid = new Lid();

	@Override
	public boolean unlucky$moving() {
		return unlucky$lid.moving();
	}

	@Inject(method = "triggerEvent", at = @At("HEAD"))
	private void unlucky$lidEvent(int id, int players, CallbackInfoReturnable<Boolean> cir) {
		ShulkerBoxBlockEntity self = (ShulkerBoxBlockEntity) (Object) this;
		if (id == 1 && self.getLevel() != null && self.getLevel().isClientSide()) {
			unlucky$lid.event(self.getBlockPos(), players > 0);
		}
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private static void unlucky$lidTick(Level level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity entity,
			CallbackInfo ci) {
		ShulkerBoxBlockEntityMixin self = (ShulkerBoxBlockEntityMixin) (Object) entity;
		if (self.unlucky$lid.moving()) {
			self.unlucky$lid.tick(pos, entity.getProgress(0) == 0 && entity.getProgress(1) == 0);
		}
	}
}
