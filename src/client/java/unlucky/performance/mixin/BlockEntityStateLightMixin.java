package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.performance.render.cache.NearbyLight;
import unlucky.performance.util.KnownLight;

/** FrameSaver: chests and similar blocks look up their light once, until something changes. */
@Mixin(BlockEntityRenderState.class)
public abstract class BlockEntityStateLightMixin {
	@WrapOperation(method = "extractBase", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/util/LightCoordsUtil;getLightCoords(Lnet/minecraft/world/level/BlockAndLightGetter;Lnet/minecraft/core/BlockPos;)I"))
	private static int unlucky$knownLight(BlockAndLightGetter level, BlockPos pos, Operation<Integer> original,
			@Local(argsOnly = true) BlockEntity blockEntity) {
		if (!NearbyLight.usable(blockEntity.getLevel())) return original.call(level, pos);
		KnownLight known = (KnownLight) blockEntity;
		if (known.unlucky$lightRevision() == NearbyLight.revision()) {
			NearbyLight.countReuse();
			return known.unlucky$light();
		}
		int light = original.call(level, pos);
		known.unlucky$keepLight(light, NearbyLight.revision());
		return light;
	}
}
